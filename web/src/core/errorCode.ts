/** Code used when a failure carries no Firebase error code. */
export const UNKNOWN_ERROR_CODE = 'unknown';

/** The Firebase error code of `error`, such as `auth/invalid-credential`, or {@link UNKNOWN_ERROR_CODE}. */
export function errorCode(error: unknown): string {
  if (typeof error === 'object' && error !== null && 'code' in error && typeof error.code === 'string') {
    return error.code;
  }
  return UNKNOWN_ERROR_CODE;
}
