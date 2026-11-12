import type { AuthResult, AuthSource, AuthUser } from '../core/auth/authSource';
import type { ProfileResult, ProfileSource, UserRole } from '../core/profile/profileSource';

/** An {@link AuthSource} the test drives: it starts loading until `emit` is called. */
export class FakeAuthSource implements AuthSource {
  private listeners = new Set<(user: AuthUser | null) => void>();
  private current: AuthUser | null | undefined;
  /** Accounts that `signIn` accepts, by email. */
  readonly accounts = new Map<string, { password: string; user: AuthUser }>();
  signOutResult: AuthResult = { ok: true };
  readonly signInCalls: Array<{ email: string; password: string }> = [];

  constructor(initial?: AuthUser | null) {
    this.current = initial;
  }

  onUserChanged(listener: (user: AuthUser | null) => void): () => void {
    this.listeners.add(listener);
    if (this.current !== undefined) listener(this.current);
    return () => this.listeners.delete(listener);
  }

  emit(user: AuthUser | null): void {
    this.current = user;
    this.listeners.forEach((listener) => listener(user));
  }

  addAccount(email: string, password: string, uid: string): AuthUser {
    const user = { uid, email };
    this.accounts.set(email, { password, user });
    return user;
  }

  async signIn(email: string, password: string): Promise<AuthResult> {
    this.signInCalls.push({ email, password });
    const account = this.accounts.get(email);
    if (!account) return { ok: false, code: 'auth/user-not-found' };
    if (account.password !== password) return { ok: false, code: 'auth/wrong-password' };
    this.emit(account.user);
    return { ok: true };
  }

  async signOut(): Promise<AuthResult> {
    if (this.signOutResult.ok) this.emit(null);
    return this.signOutResult;
  }
}

/**
 * A {@link ProfileSource} with a result per uid. A uid without one stays pending
 * until `resolve` is called, like a slow server.
 */
export class FakeProfileSource implements ProfileSource {
  private results = new Map<string, ProfileResult>();
  private pending = new Map<string, Array<(result: ProfileResult) => void>>();
  readonly calls: string[] = [];

  setRole(uid: string, role: UserRole | null): this {
    this.results.set(uid, { ok: true, role });
    return this;
  }

  setError(uid: string, code: string): this {
    this.results.set(uid, { ok: false, code });
    return this;
  }

  /** Answers the reads waiting for `uid`. Later reads get `result` straight away. */
  resolve(uid: string, result: ProfileResult): void {
    this.results.set(uid, result);
    this.pending.get(uid)?.forEach((answer) => answer(result));
    this.pending.delete(uid);
  }

  getProfile(uid: string): Promise<ProfileResult> {
    this.calls.push(uid);
    const result = this.results.get(uid);
    if (result) return Promise.resolve(result);
    return new Promise((answer) => {
      this.pending.set(uid, [...(this.pending.get(uid) ?? []), answer]);
    });
  }
}
