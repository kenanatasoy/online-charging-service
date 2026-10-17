package com.kenanatasoy.charging.application.port.out;

import com.kenanatasoy.charging.domain.model.UsageEvent;

public interface UsageEventPublisher {
    void publish(UsageEvent event);
}
