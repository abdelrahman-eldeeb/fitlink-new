package com.example.fitlink.common.realtime;

import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.auth.service.SessionOwnership;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * The signed-in device's live event stream (see {@link LiveEventHub}). Opened
 * with the ordinary bearer header — the app reads it with fetch, not
 * EventSource, precisely so the token never has to go in the URL, where it
 * would land in access logs.
 */
@RestController
@RequiredArgsConstructor
public class LiveEventsController {

    private final LiveEventHub hub;
    private final SessionOwnership sessionOwnership;

    @GetMapping(value = "/api/events/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(HttpServletResponse response) {
        AuthenticatedUser me = sessionOwnership.current();
        // No caching, and no buffering by a reverse proxy (nginx honours this
        // header) — a buffered event stream is just a slow poll.
        response.setHeader("Cache-Control", "no-cache, no-transform");
        response.setHeader("X-Accel-Buffering", "no");
        return hub.subscribe(me.userId(), me.sessionId());
    }
}
