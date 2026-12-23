import type { CapacitorConfig } from '@capacitor/cli';

const config: CapacitorConfig = {
  appId: 'com.liveconnect.app',
  appName: 'LiveConnect',
  webDir: 'dist',
  backgroundColor: '#03050c',
  server: {
    androidScheme: 'https'
  },
  plugins: {
    CapacitorHttp: {
      enabled: true
    }
  },
  android: {
    webContentsDebuggingEnabled: false
  }
};

export default config;
