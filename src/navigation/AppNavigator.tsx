import React, { useEffect, useState } from 'react';
import { createBottomTabNavigator } from '@react-navigation/bottom-tabs';
import { DeviceEventEmitter, Text } from 'react-native';
import TimerScreen from '../screens/TimerScreen';
import ChallengesScreen from '../screens/ChallengesScreen';
import SettingsScreen from '../screens/SettingsScreen';
import { loadSettings, STORAGE_CHANGED_EVENT } from '../storage/storage';
import { t, Language } from '../i18n';

const Tab = createBottomTabNavigator();

function TabIcon({ label, focused }: { label: string; focused: boolean }) {
  const icons: Record<string, string> = {
    Timer: '⏱',
    Challenges: '🏃',
    Settings: '⚙️',
  };
  return (
    <Text style={{ fontSize: 20, opacity: focused ? 1 : 0.45 }}>{icons[label] ?? '•'}</Text>
  );
}

export default function AppNavigator() {
  // Tab labels follow the language setting; route names stay English (internal ids).
  const [lang, setLang] = useState<Language>('en');

  useEffect(() => {
    const refresh = () => loadSettings().then((s) => setLang(s.language));
    refresh();
    const sub = DeviceEventEmitter.addListener(STORAGE_CHANGED_EVENT, refresh);
    return () => sub.remove();
  }, []);

  return (
    <Tab.Navigator
      screenOptions={({ route }) => ({
        headerShown: false,
        tabBarIcon: ({ focused }) => <TabIcon label={route.name} focused={focused} />,
        tabBarActiveTintColor: '#E53935',
        tabBarInactiveTintColor: '#999',
        tabBarStyle: {
          borderTopColor: '#F0F0F0',
          backgroundColor: '#fff',
        },
        tabBarLabelStyle: { fontSize: 11, fontWeight: '600' },
      })}
    >
      <Tab.Screen name="Timer" component={TimerScreen} options={{ tabBarLabel: t(lang, 'tabTimer') }} />
      <Tab.Screen name="Challenges" component={ChallengesScreen} options={{ tabBarLabel: t(lang, 'tabChallenges') }} />
      <Tab.Screen name="Settings" component={SettingsScreen} options={{ tabBarLabel: t(lang, 'tabSettings') }} />
    </Tab.Navigator>
  );
}
