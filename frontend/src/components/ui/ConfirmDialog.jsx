import Modal from './Modal';

/** Confirmation step for destructive or status-changing actions. Shows the server's error when the action fails. */
export default function ConfirmDialog({ open, title, message, confirmLabel = 'Confirm', tone = 'primary', busy = false, error = '', onConfirm, onCancel }) {
  const confirmClass = tone === 'danger'
    ? 'bg-rose-600 hover:bg-rose-700'
    : 'bg-orange-600 hover:bg-orange-700';

  return (
    <Modal
      open={open}
      title={title}
      onClose={onCancel}
      dismissible={!busy}
      footer={(
        <>
          <button type="button" onClick={onCancel} disabled={busy} className="rounded-lg border border-stone-300 px-4 py-2 text-sm font-medium hover:bg-stone-50 disabled:opacity-50">
            Cancel
          </button>
          <button type="button" onClick={onConfirm} disabled={busy} className={`rounded-lg px-4 py-2 text-sm font-semibold text-white disabled:opacity-60 ${confirmClass}`}>
            {busy ? 'Working...' : confirmLabel}
          </button>
        </>
      )}
    >
      <p className="text-sm text-stone-700">{message}</p>
      {error && <p role="alert" className="mt-3 text-sm text-rose-700">{error}</p>}
    </Modal>
  );
}
