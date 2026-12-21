package com.barkwalk.storage;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class WebImageDtos {
    private WebImageDtos() {}

    public record WebImageHit(
            String pageTitle,
            String title,
            String thumbUrl,
            String license,
            String artist) {}

    public record ImportWebPhotoRequest(
            @NotBlank @Size(max = 240) String pageTitle,
            boolean consentConfirmed) {}

    public record DownloadedWebImage(
            byte[] bytes,
            String caption,
            String sourceUrl,
            String author,
            String licenseShortName,
            String licenseUrl) {}

    public record WebImageThumb(byte[] bytes, String contentType) {}
}
