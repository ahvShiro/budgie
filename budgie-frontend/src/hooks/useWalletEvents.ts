import { API_BASE_URL } from '@/configs/env.ts';
import { session } from '@/services/session.ts';
import { useEffect, useRef } from 'react';

export const useWalletEvents = (onTransaction: (walletId: number) => void) => {
  const callbackRef = useRef(onTransaction);

  useEffect(() => {
    callbackRef.current = onTransaction;
  }, [onTransaction]);

  useEffect(() => {
    const token = session.getToken();
    if (!token) return;

    const source = new EventSource(
      `${API_BASE_URL}/api/v1/events?token=${encodeURIComponent(token)}`
    );
    source.addEventListener('transaction', (e) =>
      callbackRef.current(Number(e.data))
    );

    return () => source.close();
  }, []);
};
