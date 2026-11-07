import { Timestamp } from 'firebase-admin/firestore';
import { issueQrToken, QR_TOKEN_PATTERN } from '../src/qrToken';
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

  test('regeneratingReplacesPreviousToken', async () => {
    const first = await call<{ qrToken: string }>(issueQrToken, DRIVER_UID);
    const second = await call<{ qrToken: string }>(issueQrToken, DRIVER_UID);

    expect(second.qrToken).not.toBe(first.qrToken);
    expect(await storedToken(DRIVER_UID)).toBe(second.qrToken);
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
