import { API_BASE_URL } from '@/configs/env.ts';
import { useCurrentUser } from '@/hooks/useCurrentUser.ts';
import { session } from '@/services/session.ts';
import type { ApiWalletEventDTO } from '@/services/types.ts';
import { useEffect, useRef } from 'react';
import { useNavigate } from 'react-router-dom';
import { toast } from 'sonner';

export const useWalletEvents = (
  onEvent: (event: ApiWalletEventDTO) => void,
  currentWalletId?: number
) => {
  const user = useCurrentUser();
  const navigate = useNavigate();
  const handlerRef = useRef<(event: ApiWalletEventDTO) => void>(() => {});

  useEffect(() => {
    handlerRef.current = (event) => {
      onEvent(event);

      if (event.actorId === user?.id) return;

      toast.info(
        `A carteira ${event.walletName} foi atualizada! Dê uma olhada agora`,
        {
          id: `wallet-${event.walletId}`,
          action:
            event.walletId === currentWalletId
              ? undefined
              : {
                  label: 'Ver',
                  onClick: () => navigate(`/app/carteiras/${event.walletId}`),
                },
        }
      );
    };
  });

  useEffect(() => {
    const token = session.getToken();
    if (!token) return;

    const source = new EventSource(
      `${API_BASE_URL}/api/v1/events?token=${encodeURIComponent(token)}`
    );
    source.addEventListener('transaction', (e) =>
      handlerRef.current(JSON.parse(e.data))
    );

    return () => source.close();
  }, []);
};
