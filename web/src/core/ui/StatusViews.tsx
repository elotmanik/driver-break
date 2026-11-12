import { Messages } from './messages';

/** Full-page loading state. */
export function LoadingState() {
  return (
    <p role="status" className="status">
      {Messages.LOADING}
    </p>
  );
}

interface ErrorStateProps {
  readonly title: string;
  readonly message: string;
  readonly onRetry?: () => void;
}

/** Full-page error with what the user can do next, and a retry button when it helps. */
export function ErrorState({ title, message, onRetry }: ErrorStateProps) {
  return (
    <section className="panel">
      <h1>{title}</h1>
      <p role="alert">{message}</p>
      {onRetry && (
        <button type="button" onClick={onRetry}>
          {Messages.RETRY}
        </button>
      )}
    </section>
  );
}
