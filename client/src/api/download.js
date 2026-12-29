import { errorMessage } from './api';

/** The file name from a Content-Disposition header, if it has one. */
export function filenameFrom(header, fallback) {
  const match = /filename\*?=(?:UTF-8'')?"?([^";]+)"?/i.exec(header ?? '');
  return match ? decodeURIComponent(match[1]) : fallback;
}

/**
 * Downloads a file from the API with the signed-in user's token (a plain link cannot send it), and saves it through a
 * temporary link. Returns the response so callers can read its headers. Throws an Error with the API's message.
 */
export async function downloadFile(path, token, fallbackName) {
  const response = await fetch(`/api/${path}`, { headers: token ? { Authorization: `Bearer ${token}` } : {} });
  if (!response.ok) {
    let data = null;
    try { data = await response.json(); } catch { /* not JSON */ }
    throw new Error(errorMessage({ status: response.status, data }));
  }
  const blob = await response.blob();
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = filenameFrom(response.headers.get('Content-Disposition'), fallbackName);
  document.body.appendChild(link);
  link.click();
  link.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
  return response;
}
