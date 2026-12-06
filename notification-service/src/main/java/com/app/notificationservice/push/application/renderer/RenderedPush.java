package com.app.notificationservice.push.application.renderer;

import java.util.Map;

/** The device-independent part of a push: texts, badge, grouping key and deep-link data. */
public record RenderedPush(String title, String body, int badge, String collapseKey, Map<String, String> data) {

    public RenderedPush {
        data = Map.copyOf(data);
    }
}
