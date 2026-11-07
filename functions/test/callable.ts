import functionsTest from 'firebase-functions-test';
import { CallableFunction, CallableRequest } from 'firebase-functions/v2/https';
import { PROJECT_ID } from './setup';

const testEnv = functionsTest({ projectId: PROJECT_ID });

/** Calls a callable function as the given user, or signed out when uid is undefined. */
export async function call<T>(
  fn: CallableFunction<unknown, unknown>,
  uid: string | undefined,
  data: unknown = {},
): Promise<T> {
  const wrapped = testEnv.wrap(fn) as unknown as (request: Partial<CallableRequest>) => Promise<T>;
  return wrapped({
    data,
    auth: uid ? ({ uid, token: { uid } } as unknown as CallableRequest['auth']) : undefined,
  });
}

/** Expects the promise to reject with an HttpsError with this code. */
export async function expectHttpsError(promise: Promise<unknown>, code: string): Promise<void> {
  await expect(promise).rejects.toMatchObject({ code });
}
