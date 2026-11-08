import { Timestamp } from 'firebase-admin/firestore';
import { issueQrToken, QR_TOKEN_MIN_INTERVAL_MILLIS, QR_TOKEN_PATTERN } from '../src/qrToken';
import { call, expectHttpsError } from './callable';
import { clearFirestore, db } from './setup';

const DRIVER_UID = 'driver-1';
const MERCHANT_UID = 'merchant-1';

async function seedUser(uid: string, role: string): Promise<void> {
  await db.collection('users').doc(uid).set({
    uid,
    role,
    name: `Name ${uid}`,
    email: `${uid}@example.com`,
    createdAt: Timestamp.now(),
  });
}

async function storedToken(uid: string): Promise<unknown> {
  return (await db.collection('users').doc(uid).get()).get('qrToken');
}

async function storedIssuedAt(uid: string): Promise<Timestamp | undefined> {
  return (await db.collection('users').doc(uid).get()).get('qrTokenIssuedAt');
}

/** Moves the last issue time back, as if the driver had waited this long since. */
async function lastIssuedAgo(uid: string, millis: number): Promise<void> {
  await db.collection('users').doc(uid).update({ qrTokenIssuedAt: Timestamp.fromMillis(Date.now() - millis) });
}

beforeEach(async () => {
  await clearFirestore();
  await seedUser(DRIVER_UID, 'driver');
  await seedUser(MERCHANT_UID, 'merchant');
});

describe('issueQrToken', () => {
  test('driverGetsRandomTokenStoredOnProfile', async () => {
    const { qrToken } = await call<{ qrToken: string }>(issueQrToken, DRIVER_UID);

    expect(qrToken).toMatch(QR_TOKEN_PATTERN);
    expect(qrToken).not.toContain(DRIVER_UID);
    expect(qrToken).not.toContain('example.com');
    expect(await storedToken(DRIVER_UID)).toBe(qrToken);
  });

  test('issuingRecordsTheIssueTime', async () => {
    const before = Date.now();
    await call(issueQrToken, DRIVER_UID);

    const issuedAt = await storedIssuedAt(DRIVER_UID);
    expect(issuedAt).toBeInstanceOf(Timestamp);
    expect(issuedAt!.toMillis()).toBeGreaterThanOrEqual(before - 1_000);
  });

  test('regeneratingAfterTheMinimumIntervalReplacesPreviousToken', async () => {
    const first = await call<{ qrToken: string }>(issueQrToken, DRIVER_UID);
    await lastIssuedAgo(DRIVER_UID, QR_TOKEN_MIN_INTERVAL_MILLIS + 1_000);

    const second = await call<{ qrToken: string }>(issueQrToken, DRIVER_UID);

    expect(second.qrToken).not.toBe(first.qrToken);
    expect(await storedToken(DRIVER_UID)).toBe(second.qrToken);
  });

  test('regeneratingWithinTheMinimumIntervalIsRejectedAndKeepsToken', async () => {
    const first = await call<{ qrToken: string }>(issueQrToken, DRIVER_UID);

    await expectHttpsError(call(issueQrToken, DRIVER_UID), 'resource-exhausted');

    expect(await storedToken(DRIVER_UID)).toBe(first.qrToken);
  });

  test('regeneratingJustBeforeTheMinimumIntervalIsRejected', async () => {
    const first = await call<{ qrToken: string }>(issueQrToken, DRIVER_UID);
    await lastIssuedAgo(DRIVER_UID, QR_TOKEN_MIN_INTERVAL_MILLIS - 5_000);
    const issuedAt = await storedIssuedAt(DRIVER_UID);

    await expectHttpsError(call(issueQrToken, DRIVER_UID), 'resource-exhausted');

    expect(await storedToken(DRIVER_UID)).toBe(first.qrToken);
    expect((await storedIssuedAt(DRIVER_UID))!.isEqual(issuedAt!)).toBe(true);
  });

  test('concurrentRegenerationsIssueOnlyOneToken', async () => {
    const results = await Promise.allSettled([
      call<{ qrToken: string }>(issueQrToken, DRIVER_UID),
      call<{ qrToken: string }>(issueQrToken, DRIVER_UID),
      call<{ qrToken: string }>(issueQrToken, DRIVER_UID),
    ]);

    const issued = results.filter((r) => r.status === 'fulfilled');
    const rejected = results.filter((r) => r.status === 'rejected');
    expect(issued).toHaveLength(1);
    expect(rejected.every((r) => (r as PromiseRejectedResult).reason.code === 'resource-exhausted')).toBe(true);
    expect(await storedToken(DRIVER_UID)).toBe((issued[0] as PromiseFulfilledResult<{ qrToken: string }>).value.qrToken);
  });

  test('driverWithTokenButNoIssueTimeGetsNewToken', async () => {
    await db.collection('users').doc(DRIVER_UID).update({ qrToken: 'old-token' });

    const { qrToken } = await call<{ qrToken: string }>(issueQrToken, DRIVER_UID);

    expect(qrToken).not.toBe('old-token');
    expect(await storedToken(DRIVER_UID)).toBe(qrToken);
  });

  test('driversGetDifferentTokens', async () => {
    await seedUser('driver-2', 'driver');
    const first = await call<{ qrToken: string }>(issueQrToken, DRIVER_UID);
    const second = await call<{ qrToken: string }>(issueQrToken, 'driver-2');

    expect(second.qrToken).not.toBe(first.qrToken);
  });

  test('merchantCannotGetToken', async () => {
    await expectHttpsError(call(issueQrToken, MERCHANT_UID), 'permission-denied');
    expect(await storedToken(MERCHANT_UID)).toBeUndefined();
  });

  test('userWithoutProfileCannotGetToken', async () => {
    await expectHttpsError(call(issueQrToken, 'no-profile'), 'permission-denied');
  });

  test('signedOutCallerCannotGetToken', async () => {
    await expectHttpsError(call(issueQrToken, undefined), 'unauthenticated');
  });
});
