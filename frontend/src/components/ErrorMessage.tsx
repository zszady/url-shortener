type ErrorMessageProps = {
  message: string;
  detail?: string;
};

export function ErrorMessage({ message, detail }: ErrorMessageProps) {
  return (
    <div role="alert" className="error-message">
      <p className="error-message__text">{message}</p>
      {detail && <p className="error-message__detail">Szczegóły: {detail}</p>}
    </div>
  );
}
