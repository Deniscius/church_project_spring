/** Signale à l'écran une réponse qui tarde : en offre gratuite, le serveur peut mettre quelques minutes à démarrer. */
const SLOW_AFTER_MS = 5_000;
const listeners = new Set();
let slow = 0;

const change = (step) => {
  slow += step;
  listeners.forEach((listener) => listener());
};

export async function watchSlowness(request) {
  let counted = false;
  const timer = setTimeout(() => { counted = true; change(1); }, SLOW_AFTER_MS);
  try {
    return await request;
  } finally {
    clearTimeout(timer);
    if (counted) change(-1);
  }
}

export const isSlow = () => slow > 0;

export const onSlowChange = (listener) => {
  listeners.add(listener);
  return () => listeners.delete(listener);
};
