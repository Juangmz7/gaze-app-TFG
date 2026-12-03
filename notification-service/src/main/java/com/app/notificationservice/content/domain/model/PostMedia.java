package com.app.notificationservice.content.domain.model;

/** One media item of a post as the post events carry it (bare URLs). */
public record PostMedia(String url, String thumbnailUrl, String mediaType, int order) {

    static final String IMAGE = "IMAGE";

    public boolean isImage() {
        return IMAGE.equals(mediaType);
    }
}
