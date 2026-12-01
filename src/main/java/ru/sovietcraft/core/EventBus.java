package ru.sovietcraft.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Шина типизированных событий одного мира. */
public final class EventBus {
    private final Map<Class<?>, List<Consumer<Object>>> subscribers = new HashMap<>();

    /** Подписывает обработчик на события указанного типа. */
    public <E> void subscribe(Class<E> eventType, Consumer<? super E> handler) {
        subscribers.computeIfAbsent(eventType, ignored -> new ArrayList<>())
            .add(event -> handler.accept(eventType.cast(event)));
    }

    /** Публикует событие всем его текущим подписчикам. */
    public void publish(Object event) {
        for (Consumer<Object> handler : List.copyOf(subscribers.getOrDefault(event.getClass(), List.of()))) {
            handler.accept(event);
        }
    }
}
