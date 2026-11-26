/** An error the UI can show. `message` is safe to display, `fieldErrors` maps form fields to messages. */
export class ApiError extends Error {
  constructor(message, { status = 0, fieldErrors = {} } = {}) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.fieldErrors = fieldErrors;
  }
}

const DEFAULT_MESSAGES = {
  400: 'Please check the highlighted fields and try again.',
  401: 'Your session has expired. Please sign in again.',
  403: 'You do not have permission to do this.',
  404: 'The requested record was not found.',
  409: 'This change conflicts with existing data.',
  422: 'This request breaks a business rule.',
  423: 'This account is temporarily locked. Try again later.',
  500: 'The server could not complete the request. Try again later.',
};

/** Converts an Axios error (or an ApiError) into an ApiError with the server's ProblemDetail message. */
export function toApiError(error) {
  if (error instanceof ApiError) {
    return error;
  }
  if (error.response) {
    const status = error.response.status;
    const body = error.response.data ?? {};
    const message = body.detail || DEFAULT_MESSAGES[status] || 'The request could not be completed.';
    return new ApiError(message, { status, fieldErrors: body.errors ?? {} });
  }
  if (error.request) {
    return new ApiError('Cannot reach the server. Check your connection and try again.');
  }
  return new ApiError(error.message || 'Unexpected error.');
}
