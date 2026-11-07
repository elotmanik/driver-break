import { CallableOptions } from 'firebase-functions/v2/https';

/** Keep in sync with FirebaseSetup.FUNCTIONS_REGION in the app. */
export const FUNCTIONS_REGION = 'europe-west1';

export const callableOptions: CallableOptions = {
  region: FUNCTIONS_REGION,
  maxInstances: 10,
};
