import { ChallengeTag, SessionType } from '../types';

export type Language = 'en' | 'pl';

// Flat key → string dictionaries. `en` is the source of truth for the key set;
// `pl` is type-checked against it so a missing translation is a compile error.
const en = {
  // Tabs
  tabTimer: 'Timer',
  tabChallenges: 'Challenges',
  tabSettings: 'Settings',
  // Timer screen
  sessionFocus: 'Focus',
  sessionShortBreak: 'Short Break',
  sessionLongBreak: 'Long Break',
  start: 'Start',
  pause: 'Pause',
  reset: 'Reset',
  skip: 'Skip',
  back: 'Back',
  breakChallenge: 'Break Challenge',
  done: 'Done',
  tryDifferent: 'Try a different one',
  challenge: 'Challenge',
  tapForAnother: 'tap for another',
  // Notifications / alarm
  notifTitle: 'Pomodoro',
  workComplete: 'Work session complete! Time for a break.',
  breakOver: 'Break over! Back to work.',
  countdownWork: 'Work session',
  countdownShortBreak: 'Short break',
  countdownLongBreak: 'Long break',
  alarmHeadlineWork: 'Focus session done!',
  alarmHeadlineBreak: 'Break over!',
  dismiss: 'Dismiss',
  channelWorkName: 'Work session end',
  channelBreakName: 'Break end',
  fsiTitle: 'Allow full-screen alerts',
  fsiBody: 'To wake the screen when your timer ends, grant Pomo permission to show full-screen notifications.',
  fsiNotNow: 'Not now',
  fsiOpenSettings: 'Open Settings',
  // Settings screen
  settings: 'Settings',
  timerDurations: 'Timer Durations',
  work: 'Work',
  workDesc: 'Focus session length',
  shortBreakSetting: 'Short Break',
  shortBreakDesc: 'Break after each session',
  longBreakSetting: 'Long Break',
  longBreakDesc: 'Break after every 4 sessions',
  minutes: 'min',
  behaviour: 'Behaviour',
  autoStart: 'Auto-start',
  autoStartDesc: 'Start next session automatically',
  persistentNotif: 'Always-on notification',
  persistentNotifDesc: 'Keep notification visible between sessions',
  insistentAlarm: 'Insistent alarm',
  insistentAlarmDesc: 'Keep sounding and flashing until you dismiss the alert',
  inlineChallenge: 'Challenge on timer',
  inlineChallengeDesc: 'Show the break challenge on the timer screen instead of a separate view',
  diverseChallenges: 'Diverse challenges',
  diverseChallengesDesc: 'Bias next challenge toward a different group',
  language: 'Language',
  resetDefaults: 'Reset to defaults',
  clearHistory: 'Clear challenge history',
  clearHistoryTitle: 'Clear challenge history?',
  clearHistoryDesc: 'Resets group diversity and recent challenge tracking. Your challenges are not affected.',
  clear: 'Clear',
  clearAllData: 'Clear all data',
  factoryResetTitle: 'Reset everything?',
  factoryResetDesc: 'This will clear all challenges, groups, and settings.',
  cancel: 'Cancel',
  // Challenges screen
  breakChallenges: 'Break Challenges',
  addGroupBtn: '+ Group',
  addBtn: '+ Add',
  add: 'Add',
  create: 'Create',
  save: 'Save',
  delete: 'Delete',
  newGroup: 'New Group',
  groupNamePlaceholder: 'Group name...',
  challengePlaceholder: "What's the challenge?",
  editChallenge: 'Edit Challenge',
  challengeNamePlaceholder: 'Challenge name...',
  tags: 'Tags',
  deleteChallengeTitle: 'Delete challenge?',
  emptyGroup: 'This group is empty.',
  noChallengesYet: 'No challenges yet',
  noGroupsYet: 'No groups yet. Tap "+ Group" to create one.',
  // Tags
  tagLongBreak: 'Long break',
  tagShortBreak: 'Short break',
  tagOncePerDay: 'Once/day',
} as const;

export type TranslationKey = keyof typeof en;

const pl: Record<TranslationKey, string> = {
  // Tabs
  tabTimer: 'Minutnik',
  tabChallenges: 'Wyzwania',
  tabSettings: 'Ustawienia',
  // Timer screen
  sessionFocus: 'Koncentracja',
  sessionShortBreak: 'Krótka przerwa',
  sessionLongBreak: 'Długa przerwa',
  start: 'Start',
  pause: 'Pauza',
  reset: 'Reset',
  skip: 'Pomiń',
  back: 'Cofnij',
  breakChallenge: 'Wyzwanie na przerwę',
  done: 'Zrobione',
  tryDifferent: 'Spróbuj innego',
  challenge: 'Wyzwanie',
  tapForAnother: 'dotknij po inne',
  // Notifications / alarm
  notifTitle: 'Pomodoro',
  workComplete: 'Sesja pracy zakończona! Czas na przerwę.',
  breakOver: 'Koniec przerwy! Wracaj do pracy.',
  countdownWork: 'Sesja pracy',
  countdownShortBreak: 'Krótka przerwa',
  countdownLongBreak: 'Długa przerwa',
  alarmHeadlineWork: 'Sesja koncentracji zakończona!',
  alarmHeadlineBreak: 'Koniec przerwy!',
  dismiss: 'Wyłącz',
  channelWorkName: 'Koniec sesji pracy',
  channelBreakName: 'Koniec przerwy',
  fsiTitle: 'Zezwól na alerty pełnoekranowe',
  fsiBody: 'Aby wybudzić ekran po zakończeniu minutnika, zezwól Pomo na pokazywanie pełnoekranowych powiadomień.',
  fsiNotNow: 'Nie teraz',
  fsiOpenSettings: 'Otwórz ustawienia',
  // Settings screen
  settings: 'Ustawienia',
  timerDurations: 'Czasy minutnika',
  work: 'Praca',
  workDesc: 'Długość sesji koncentracji',
  shortBreakSetting: 'Krótka przerwa',
  shortBreakDesc: 'Przerwa po każdej sesji',
  longBreakSetting: 'Długa przerwa',
  longBreakDesc: 'Przerwa co 4 sesje',
  minutes: 'min',
  behaviour: 'Zachowanie',
  autoStart: 'Auto-start',
  autoStartDesc: 'Automatycznie rozpoczynaj następną sesję',
  persistentNotif: 'Stałe powiadomienie',
  persistentNotifDesc: 'Powiadomienie widoczne między sesjami',
  insistentAlarm: 'Natarczywy alarm',
  insistentAlarmDesc: 'Dzwoni i miga, dopóki nie wyłączysz alarmu',
  inlineChallenge: 'Wyzwanie na minutniku',
  inlineChallengeDesc: 'Pokazuj wyzwanie na ekranie minutnika zamiast osobnego widoku',
  diverseChallenges: 'Różnorodne wyzwania',
  diverseChallengesDesc: 'Preferuj wyzwanie z innej grupy',
  language: 'Język',
  resetDefaults: 'Przywróć domyślne',
  clearHistory: 'Wyczyść historię wyzwań',
  clearHistoryTitle: 'Wyczyścić historię wyzwań?',
  clearHistoryDesc: 'Resetuje różnorodność grup i śledzenie ostatnich wyzwań. Twoje wyzwania pozostaną bez zmian.',
  clear: 'Wyczyść',
  clearAllData: 'Usuń wszystkie dane',
  factoryResetTitle: 'Zresetować wszystko?',
  factoryResetDesc: 'Usunie to wszystkie wyzwania, grupy i ustawienia.',
  cancel: 'Anuluj',
  // Challenges screen
  breakChallenges: 'Wyzwania na przerwy',
  addGroupBtn: '+ Grupa',
  addBtn: '+ Dodaj',
  add: 'Dodaj',
  create: 'Utwórz',
  save: 'Zapisz',
  delete: 'Usuń',
  newGroup: 'Nowa grupa',
  groupNamePlaceholder: 'Nazwa grupy...',
  challengePlaceholder: 'Jakie wyzwanie?',
  editChallenge: 'Edytuj wyzwanie',
  challengeNamePlaceholder: 'Nazwa wyzwania...',
  tags: 'Tagi',
  deleteChallengeTitle: 'Usunąć wyzwanie?',
  emptyGroup: 'Ta grupa jest pusta.',
  noChallengesYet: 'Brak wyzwań',
  noGroupsYet: 'Brak grup. Dotknij „+ Grupa”, aby utworzyć.',
  // Tags
  tagLongBreak: 'Długa przerwa',
  tagShortBreak: 'Krótka przerwa',
  tagOncePerDay: 'Raz dziennie',
};

const dicts: Record<Language, Record<TranslationKey, string>> = { en, pl };

export function t(lang: Language, key: TranslationKey): string {
  return dicts[lang]?.[key] ?? en[key];
}

export function sessionLabel(lang: Language, type: SessionType): string {
  switch (type) {
    case 'work':       return t(lang, 'sessionFocus');
    case 'shortBreak': return t(lang, 'sessionShortBreak');
    case 'longBreak':  return t(lang, 'sessionLongBreak');
  }
}

export function tagLabel(lang: Language, tag: ChallengeTag): string {
  switch (tag) {
    case 'long-break-only':  return t(lang, 'tagLongBreak');
    case 'short-break-only': return t(lang, 'tagShortBreak');
    case 'once-a-day':       return t(lang, 'tagOncePerDay');
  }
}

// Parametrized strings (kept as helpers so the dictionaries stay flat strings).
export function addToGroupTitle(lang: Language, group: string): string {
  return lang === 'pl' ? `Dodaj do ${group}` : `Add to ${group}`;
}

export function deleteGroupTitle(lang: Language, group: string): string {
  return lang === 'pl' ? `Usunąć „${group}”?` : `Delete "${group}"?`;
}

export function deleteGroupDesc(lang: Language, count: number): string {
  if (lang === 'pl') {
    // Polish plural: 1 wyzwanie / 2-4 wyzwania / 5+ wyzwań (and 12-14 → wyzwań)
    const mod10 = count % 10;
    const mod100 = count % 100;
    const noun = count === 1 ? 'wyzwanie'
      : (mod10 >= 2 && mod10 <= 4 && !(mod100 >= 12 && mod100 <= 14)) ? 'wyzwania'
      : 'wyzwań';
    return `Usunie to też ${count} ${noun} z tej grupy.`;
  }
  return `This will also delete ${count} challenge${count > 1 ? 's' : ''} in this group.`;
}
