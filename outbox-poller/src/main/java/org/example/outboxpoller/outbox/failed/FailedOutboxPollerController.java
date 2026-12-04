package org.example.outboxpoller.outbox.failed;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("${api-path.failed-outbox-poller.base}")
@RequiredArgsConstructor
public class FailedOutboxPollerController {

    private final FailedOutboxPollerState state;

    @PutMapping("${api-path.failed-outbox-poller.start}")
    public String start() {
        state.start();
        return "failed outbox poller start";
    }

    @PutMapping("${api-path.failed-outbox-poller.stop}")
    public String stop() {
        state.stop();
        return "failed outbox poller stop";
    }
}
