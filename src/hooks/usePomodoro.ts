import { useState, useEffect, useRef, useCallback } from 'react';
import { AppState, AppStateStatus, DeviceEventEmitter, NativeModules, Platform } from 'react-native';
import * as Notifications from 'expo-notifications';
import { Audio } from 'expo-av';
import { SessionType, Settings } from '../types';
import { saveTimerState, loadTimerState } from '../storage/storage';
import { t, Language } from '../i18n';
import { CHANNEL_WORK, CHANNEL_BREAK } from '../../App';

const soundAssets = {
  work: require('../../assets/ding2.wav'),
  break: require('../../assets/ding.wav'),
};

const soundFiles = { work: 'ding2.wav', break: 'ding.wav' };

// On Android use AlarmSound native module so audio routes through alarm volume stream.
// On iOS (or if module missing) fall back to expo-av.
async function playSound(type: 'work' | 'break', asset: ReturnType<typeof require>) {
  if (Platform.OS === 'android' && NativeModules.AlarmSound) {
    NativeModules.AlarmSound.play(soundFiles[type]);
    return;
  }
  try {
    const { sound } = await Audio.Sound.createAsync(asset);
    await sound.playAsync();
    sound.setOnPlaybackStatusUpdate((status) => {
      if (status.isLoaded && status.didJustFinish) sound.unloadAsync();
    });
  } catch (e) {
    // non-critical
  }
}

interface UsePomodoroOptions {
  settings: Settings;
  onBreakStart: (breakType: SessionType) => void;
}

interface UsePomodoroReturn {
  sessionType: SessionType;
  timeRemaining: number;
  isRunning: boolean;
  completedPomodoros: number;
  sessionDurationSeconds: number;
  start: () => void;
  pause: () => void;
  reset: () => void;
  skip: () => void;
  seekTo: (seconds: number) => void;
  scrubTo: (seconds: number) => void;
  stopAlarm: () => void;
  // Undo the last session transition (missed break, accidental skip). Returns the restored
  // session type, or null when there is nothing to go back to.
  goBack: () => SessionType | null;
  canGoBack: boolean;
}

function sessionDuration(type: SessionType, settings: Settings): number {
  switch (type) {
    case 'work':       return settings.workDuration * 60;
    case 'shortBreak': return settings.shortBreakDuration * 60;
    case 'longBreak':  return settings.longBreakDuration * 60;
  }
}

function sessionLabel(type: SessionType, lang: Language): string {
  return type === 'work' ? t(lang, 'workComplete') : t(lang, 'breakOver');
}

async function cancelScheduledNotifications() {
  await Notifications.cancelAllScheduledNotificationsAsync();
}

async function scheduleEndNotification(title: string, body: string, fireAt: Date, sessionType: SessionType, insistent: boolean, lang: Language) {
  const channelId = sessionType === 'work' ? CHANNEL_WORK : CHANNEL_BREAK;
  const sound = sessionType === 'work' ? 'ding2.wav' : 'ding.wav';
  await cancelScheduledNotifications();
  if (Platform.OS === 'android' && NativeModules.AlarmSound) {
    // On Android, AlarmService handles the notification — skip expo-notifications to avoid duplicates.
    // Pass isBreak explicitly so the native side never has to sniff the (localizable) body text.
    // The insistent flag and all localized strings (incl. AlarmActivity's headline/Dismiss) are
    // snapshotted here (schedule time) — AlarmService can't ask JS at fire time.
    const headline = sessionType === 'work' ? t(lang, 'alarmHeadlineWork') : t(lang, 'alarmHeadlineBreak');
    NativeModules.AlarmSound.scheduleAlarm(
      fireAt.getTime(), title, body, sound, sessionType !== 'work', insistent,
      headline, t(lang, 'dismiss')
    );
  } else {
    await Notifications.scheduleNotificationAsync({
      content: { title, body, sound },
      trigger: { type: Notifications.SchedulableTriggerInputTypes.DATE, date: fireAt, channelId },
    });
  }
}

function cancelAlarmActivity() {
  if (Platform.OS === 'android' && NativeModules.AlarmSound) {
    NativeModules.AlarmSound.cancelAlarm();
  }
}

// Stop a looping insistent alarm (no-op when nothing is looping). Deliberately NOT part of
// cancelAlarm(): advanceSession cancels the pending alarm at the same instant the native side
// starts playing, so tying them together would kill the insistent sound as soon as it began.
function stopInsistentAlarm() {
  if (Platform.OS === 'android' && NativeModules.AlarmSound?.stopInsistent) {
    NativeModules.AlarmSound.stopInsistent();
  }
}

function sessionCountdownLabel(type: SessionType, lang: Language): string {
  switch (type) {
    case 'work':       return t(lang, 'countdownWork');
    case 'shortBreak': return t(lang, 'countdownShortBreak');
    case 'longBreak':  return t(lang, 'countdownLongBreak');
  }
}

function showCountdownNotification(endTimeMs: number, totalDurationMs: number, sessionType: SessionType, lang: Language) {
  if (Platform.OS === 'android' && NativeModules.AlarmSound) {
    NativeModules.AlarmSound.showCountdownNotification(
      endTimeMs, totalDurationMs, sessionCountdownLabel(sessionType, lang), sessionType !== 'work'
    );
  }
}

function cancelCountdownNotification() {
  if (Platform.OS === 'android' && NativeModules.AlarmSound) {
    NativeModules.AlarmSound.cancelCountdownNotification();
  }
}

function showIdleNotification(label: string, timeText: string, isBreak: boolean) {
  if (Platform.OS === 'android' && NativeModules.AlarmSound) {
    NativeModules.AlarmSound.showIdleNotification(label, timeText, isBreak);
  }
}

function formatDuration(seconds: number): string {
  const m = Math.floor(seconds / 60);
  const s = seconds % 60;
  return `${m}:${s.toString().padStart(2, '0')}`;
}

function pauseCountdownNotification(remainingMs: number) {
  if (Platform.OS === 'android' && NativeModules.AlarmSound) {
    NativeModules.AlarmSound.pauseCountdownNotification(remainingMs);
  }
}

export function usePomodoro({ settings, onBreakStart }: UsePomodoroOptions): UsePomodoroReturn {
  const [sessionType, setSessionType] = useState<SessionType>('work');
  const [timeRemaining, setTimeRemaining] = useState<number>(sessionDuration('work', settings));
  const [isRunning, setIsRunning] = useState(false);
  const [completedPomodoros, setCompletedPomodoros] = useState(0);
  const [canGoBack, setCanGoBack] = useState(false);

  // Snapshot of the state before the last transition, so goBack() can undo it (depth 1).
  const prevSessionRef = useRef<{ sessionType: SessionType; completedPomodoros: number } | null>(null);

  // endTime: the absolute timestamp when the current session ends
  const endTimeRef = useRef<number | null>(null);
  const intervalRef = useRef<ReturnType<typeof setInterval> | null>(null);
  const sessionTypeRef = useRef(sessionType);
  const completedRef = useRef(completedPomodoros);
  const settingsRef = useRef(settings);
  const isRunningRef = useRef(isRunning);
  // True while the user is dragging the slider — suppress tick updates to avoid fighting the thumb
  const isScrubbingRef = useRef(false);
  // False until the persisted session has been read on mount — guards the persist effect from
  // clobbering saved state with initial defaults before we've had a chance to restore it.
  const didRehydrateRef = useRef(false);

  sessionTypeRef.current = sessionType;
  completedRef.current = completedPomodoros;
  settingsRef.current = settings;
  isRunningRef.current = isRunning;

  // Persist the current session snapshot (reads refs, so it's correct from effects and callbacks
  // alike). Guarded until rehydration so we don't overwrite saved state with mount-time defaults.
  const persistTimerState = useCallback(() => {
    if (!didRehydrateRef.current) return;
    saveTimerState({
      endTime: endTimeRef.current,
      sessionType: sessionTypeRef.current,
      completedPomodoros: completedRef.current,
      isRunning: isRunningRef.current,
    });
  }, []);

  // Only reset displayed time when actual duration settings change, not on every poll-created object
  useEffect(() => {
    if (!isRunning) {
      setTimeRemaining(sessionDuration(sessionType, settings));
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [settings.workDuration, settings.shortBreakDuration, settings.longBreakDuration]);

  // On mount, restore a session interrupted by a process kill (aggressive OEM battery managers
  // routinely kill backgrounded apps). The native alarm is scheduled via AlarmManager, which
  // survives death independently, so restoring here just re-syncs the UI with it.
  useEffect(() => {
    loadTimerState().then((s) => {
      didRehydrateRef.current = true;
      // Only restore a session that was actually mid-countdown when the process died — resuming a
      // live timer is the valuable case and can't be stale. Idle or already-ended states fall
      // through to the normal fresh 'work' session, so cold starts aren't surprising.
      if (s && s.isRunning && s.endTime && s.endTime > Date.now()) {
        setCompletedPomodoros(s.completedPomodoros);
        setSessionType(s.sessionType);
        // Resume the countdown. Setting isRunning re-arms the native alarm; setAlarmClock replaces
        // the still-pending one at the same endTime, so there's no duplicate.
        endTimeRef.current = s.endTime;
        setTimeRemaining(Math.max(1, Math.ceil((s.endTime - Date.now()) / 1000)));
        setIsRunning(true);
      }
    });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const advanceSession = useCallback((notify: boolean = true) => {
    const current = sessionTypeRef.current;
    const completed = completedRef.current;
    // Remember where we came from so the user can undo a missed/accidental transition.
    prevSessionRef.current = { sessionType: current, completedPomodoros: completed };
    setCanGoBack(true);
    const androidNative = Platform.OS === 'android' && !!NativeModules.AlarmSound;
    // overdueMs guards the iOS/Expo path only: if the app resumes long after the session ended,
    // skip the stale in-app sound. Android never plays from JS (the native side owns sound).
    const overdueMs = endTimeRef.current ? Math.max(0, Date.now() - endTimeRef.current) : 0;
    const shouldNotify = notify && overdueMs < 3000;

    cancelScheduledNotifications();
    cancelAlarmActivity();
    if (!settingsRef.current.persistentNotification) {
      cancelCountdownNotification();
    }
    // On Android the native AlarmService is the SINGLE sound authority (foreground: in-process
    // play; locked: AlarmActivity; unlocked: the alarm notification channel). JS never plays or
    // posts here — that removes the JS-vs-native double-sound race that no AppState/flag guard
    // could fully close (MainActivity is showWhenLocked, so the app reads "active" even when the
    // device is locked). This branch is the non-Android (iOS/Expo) path only.
    if (shouldNotify && !androidNative) {
      playSound(current === 'work' ? 'work' : 'break', current === 'work' ? soundAssets.work : soundAssets.break);
      Notifications.scheduleNotificationAsync({
        content: {
          title: t(settingsRef.current.language, 'notifTitle'),
          body: sessionLabel(current, settingsRef.current.language),
          sound: current === 'work' ? 'ding2.wav' : 'ding.wav',
        },
        trigger: null,
      });
    }

    endTimeRef.current = null;
    const autoStart = settingsRef.current.autoStart;

    let nextType: SessionType;
    let nextDuration: number;
    if (current === 'work') {
      const newCount = completed + 1;
      setCompletedPomodoros(newCount);
      nextType = newCount % 4 === 0 ? 'longBreak' : 'shortBreak';
      nextDuration = sessionDuration(nextType, settingsRef.current);
      setSessionType(nextType);
      setTimeRemaining(nextDuration);
      onBreakStart(nextType);
    } else {
      nextType = 'work';
      nextDuration = sessionDuration('work', settingsRef.current);
      setSessionType(nextType);
      setTimeRemaining(nextDuration);
    }

    if (settingsRef.current.persistentNotification && !autoStart) {
      showIdleNotification(sessionCountdownLabel(nextType, settingsRef.current.language), formatDuration(nextDuration), nextType !== 'work');
    }

    // Force a false→true transition so the isRunning effect always re-fires when auto-starting.
    // If the timer completed while running, setIsRunning(true) alone is a no-op (no state change).
    setIsRunning(false);
    if (autoStart) setTimeout(() => setIsRunning(true), 0);
  }, [onBreakStart]);

  const advanceSessionRef = useRef(advanceSession);
  advanceSessionRef.current = advanceSession;

  // Tick: derive timeRemaining from endTime so background time is accounted for
  const tick = useCallback(() => {
    if (!endTimeRef.current || isScrubbingRef.current) return;
    const remaining = Math.ceil((endTimeRef.current - Date.now()) / 1000);
    if (remaining <= 0) {
      if (intervalRef.current) clearInterval(intervalRef.current);
      intervalRef.current = null;
      advanceSessionRef.current(true);
    } else {
      setTimeRemaining(remaining);
    }
  }, []);

  useEffect(() => {
    if (isRunning) {
      // Set endTime based on current timeRemaining if not already set
      if (!endTimeRef.current) {
        endTimeRef.current = Date.now() + timeRemaining * 1000;
      }
      // Schedule notification at the exact end time
      scheduleEndNotification(
        t(settingsRef.current.language, 'notifTitle'),
        sessionLabel(sessionTypeRef.current, settingsRef.current.language),
        new Date(endTimeRef.current),
        sessionTypeRef.current,
        settingsRef.current.insistentAlarm,
        settingsRef.current.language
      );
      showCountdownNotification(endTimeRef.current, sessionDuration(sessionTypeRef.current, settingsRef.current) * 1000, sessionTypeRef.current, settingsRef.current.language);
      intervalRef.current = setInterval(tick, 500);
    } else {
      if (intervalRef.current) {
        clearInterval(intervalRef.current);
        intervalRef.current = null;
      }
      cancelScheduledNotifications();
      cancelAlarmActivity();
      // Persist remaining time into endTime offset for next resume
      endTimeRef.current = null;
    }
    return () => {
      if (intervalRef.current) clearInterval(intervalRef.current);
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [isRunning]);

  // Persist the session snapshot on every transition so a process kill can restore it. Declared
  // after the isRunning effect so endTimeRef is already set/cleared by the time this reads it.
  useEffect(() => {
    persistTimerState();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [sessionType, completedPomodoros, isRunning]);

  // Show or hide idle notification when persistentNotification setting changes
  useEffect(() => {
    if (isRunningRef.current) return;
    if (settings.persistentNotification) {
      const dur = sessionDuration(sessionTypeRef.current, settingsRef.current);
      showIdleNotification(sessionCountdownLabel(sessionTypeRef.current, settingsRef.current.language), formatDuration(dur), sessionTypeRef.current !== 'work');
    } else {
      cancelCountdownNotification();
    }
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [settings.persistentNotification]);

  // When app returns to foreground while running, recalc immediately
  useEffect(() => {
    const handler = (nextState: AppStateStatus) => {
      if (nextState === 'active' && isRunningRef.current && endTimeRef.current) {
        tick();
      }
    };
    const sub = AppState.addEventListener('change', handler);
    return () => sub.remove();
  }, [tick]);

  // Listen for Pause/Resume taps from the countdown notification action buttons
  const pauseRef = useRef<(() => void) | null>(null);
  const startRef = useRef<(() => void) | null>(null);

  const start = useCallback(() => {
    stopInsistentAlarm();
    // endTimeRef is set fresh in the isRunning effect
    setIsRunning(true);
  }, []);

  const pause = useCallback(() => {
    stopInsistentAlarm();
    // Save remaining time so resume continues from where we left off
    if (endTimeRef.current) {
      const remaining = Math.ceil((endTimeRef.current - Date.now()) / 1000);
      const clamped = Math.max(0, remaining);
      setTimeRemaining(clamped);
      pauseCountdownNotification(clamped * 1000);
    }
    endTimeRef.current = null;
    setIsRunning(false);
  }, []);

  // Keep refs up to date so the notification button listener always calls the latest callbacks
  pauseRef.current = pause;
  startRef.current = start;

  useEffect(() => {
    if (Platform.OS !== 'android') return;
    const pauseSub  = DeviceEventEmitter.addListener('POMO_PAUSE',  () => { if (isRunningRef.current)  pauseRef.current?.(); });
    const resumeSub = DeviceEventEmitter.addListener('POMO_RESUME', () => { if (!isRunningRef.current) startRef.current?.(); });
    return () => { pauseSub.remove(); resumeSub.remove(); };
  }, []);

  const reset = useCallback(() => {
    stopInsistentAlarm();
    endTimeRef.current = null;
    setIsRunning(false);
    const dur = sessionDuration(sessionTypeRef.current, settingsRef.current);
    setTimeRemaining(dur);
    if (settingsRef.current.persistentNotification) {
      showIdleNotification(sessionCountdownLabel(sessionTypeRef.current, settingsRef.current.language), formatDuration(dur), sessionTypeRef.current !== 'work');
    } else {
      cancelCountdownNotification();
    }
  }, []);

  const skip = useCallback(() => {
    stopInsistentAlarm();
    endTimeRef.current = null;
    setIsRunning(false);
    advanceSessionRef.current(false);
  }, []);

  // Live scrub: update display only, suppress tick updates while dragging
  const scrubTo = useCallback((seconds: number) => {
    isScrubbingRef.current = true;
    setTimeRemaining(Math.max(1, Math.round(seconds)));
  }, []);

  // Commit: clear scrub flag, update endTimeRef and reschedule notification
  const seekTo = useCallback((seconds: number) => {
    isScrubbingRef.current = false;
    const clamped = Math.max(1, Math.round(seconds));
    setTimeRemaining(clamped);
    if (isRunningRef.current) {
      endTimeRef.current = Date.now() + clamped * 1000;
      scheduleEndNotification(
        t(settingsRef.current.language, 'notifTitle'),
        sessionLabel(sessionTypeRef.current, settingsRef.current.language),
        new Date(endTimeRef.current),
        sessionTypeRef.current,
        settingsRef.current.insistentAlarm,
        settingsRef.current.language
      );
      showCountdownNotification(endTimeRef.current, sessionDuration(sessionTypeRef.current, settingsRef.current) * 1000, sessionTypeRef.current, settingsRef.current.language);
    } else {
      endTimeRef.current = null;
    }
    // Seeking moves endTime without changing sessionType/isRunning, so the persist effect won't
    // fire — save explicitly so a kill mid-seek restores the right remaining time.
    persistTimerState();
  }, [persistTimerState]);

  const totalDuration = sessionDuration(sessionType, settingsRef.current);

  // Lets the session-end UI (break-challenge modal) end an insistent loop explicitly.
  const stopAlarm = useCallback(() => { stopInsistentAlarm(); }, []);

  // Undo the last transition: restore the previous session type and pomodoro count (a fresh,
  // paused session of that type). Covers both directions — back to a missed break (count is
  // decremented since the work->break transition incremented it) and back to work after an
  // unwanted break start.
  const goBack = useCallback((): SessionType | null => {
    const prev = prevSessionRef.current;
    if (!prev) return null;
    prevSessionRef.current = null;
    setCanGoBack(false);
    stopInsistentAlarm();
    endTimeRef.current = null;
    setIsRunning(false);
    setSessionType(prev.sessionType);
    setCompletedPomodoros(prev.completedPomodoros);
    const dur = sessionDuration(prev.sessionType, settingsRef.current);
    setTimeRemaining(dur);
    if (settingsRef.current.persistentNotification) {
      showIdleNotification(sessionCountdownLabel(prev.sessionType, settingsRef.current.language), formatDuration(dur), prev.sessionType !== 'work');
    } else {
      cancelCountdownNotification();
    }
    return prev.sessionType;
  }, []);

  return { sessionType, timeRemaining, isRunning, completedPomodoros, sessionDurationSeconds: totalDuration, start, pause, reset, skip, seekTo, scrubTo, stopAlarm, goBack, canGoBack };
}
