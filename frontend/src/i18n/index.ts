import i18n from 'i18next';
import { initReactI18next } from 'react-i18next';
import enGB from './en-GB.json';

export const defaultNS = 'translation';

declare module 'i18next' {
  interface CustomTypeOptions {
    defaultNS: typeof defaultNS;
    resources: { translation: typeof enGB };
  }
}

void i18n.use(initReactI18next).init({
  lng: 'en-GB',
  fallbackLng: 'en-GB',
  supportedLngs: ['en-GB'],
  resources: { 'en-GB': { translation: enGB } },
  interpolation: { escapeValue: false },
  returnNull: false,
});

export default i18n;
