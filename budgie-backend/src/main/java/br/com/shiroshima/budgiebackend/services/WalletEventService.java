package br.com.shiroshima.budgiebackend.services;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import br.com.shiroshima.budgiebackend.events.TransactionChangedEvent;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class WalletEventService {

    private static final long TIMEOUT_MS = 30 * 60 * 1000L;

    private final UserService userService;
    private final WalletMemberService walletMemberService;

    private final Map<Long, List<SseEmitter>> connections = new ConcurrentHashMap<>();


    private boolean send(SseEmitter emitter, String eventName, Object data) {
        try {
            emitter.send(SseEmitter.event().name(eventName).data(data, MediaType.APPLICATION_JSON));
            return true;
        } catch (IOException | IllegalStateException e) {
            return false;
        }
    }


    public SseEmitter register(Long userId) {
        SseEmitter emitter = new SseEmitter(TIMEOUT_MS);
        List<SseEmitter> userEmitters = connections.computeIfAbsent(userId, id -> new CopyOnWriteArrayList<>());
        userEmitters.add(emitter);

        emitter.onCompletion(() -> userEmitters.remove(emitter));
        emitter.onTimeout(() -> userEmitters.remove(emitter));
        emitter.onError(e -> userEmitters.remove(emitter));

        send(emitter, "connected", "ok");
        return emitter;
    }

    public SseEmitter subscribe() {
        return register(userService.fetchAuthenticatedUser().getId());
    }

    public void notifyUsers(List<Long> userIds, String eventName, Object data) {
        for (Long userId : userIds) {
            List<SseEmitter> userEmitters = connections.get(userId);
            if (userEmitters == null) continue;

            for (SseEmitter emitter : userEmitters) {
                if (!send(emitter, eventName, data)) {
                    userEmitters.remove(emitter);
                }
            }
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onTransactionChanged(TransactionChangedEvent event) {
        List<Long> memberIds = walletMemberService.fetchByWallet(event.walletId()).stream()
            .map(member -> member.getUser().getId())
            .toList();

        notifyUsers(memberIds, "transaction", event);
    }

}
