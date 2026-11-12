import { EMULATOR_PROJECT_ID, readFirebaseSettings } from './firebase';

const realConfig = {
  VITE_FIREBASE_API_KEY: 'fake-key',
  VITE_FIREBASE_AUTH_DOMAIN: 'fake-project.firebaseapp.com',
  VITE_FIREBASE_PROJECT_ID: 'fake-project',
  VITE_FIREBASE_APP_ID: 'app-id',
};

describe('readFirebaseSettings', () => {
  it('uses the demo project in emulator mode, ignoring the real config', () => {
    const settings = readFirebaseSettings({ ...realConfig, VITE_USE_FIREBASE_EMULATOR: 'true' });

    expect(settings.useEmulator).toBe(true);
    expect(settings.options.projectId).toBe(EMULATOR_PROJECT_ID);
    expect(EMULATOR_PROJECT_ID).toBe('demo-driver-break');
  });

  it('uses the configured project outside emulator mode', () => {
    const settings = readFirebaseSettings(realConfig);

    expect(settings.useEmulator).toBe(false);
    expect(settings.options).toEqual({
      apiKey: 'fake-key',
      authDomain: 'fake-project.firebaseapp.com',
      projectId: 'fake-project',
      appId: 'app-id',
    });
  });

  it('names every missing variable outside emulator mode', () => {
    expect(() => readFirebaseSettings({ VITE_FIREBASE_API_KEY: 'fake-key' })).toThrow(
      'VITE_FIREBASE_AUTH_DOMAIN, VITE_FIREBASE_PROJECT_ID, VITE_FIREBASE_APP_ID',
    );
  });
});
