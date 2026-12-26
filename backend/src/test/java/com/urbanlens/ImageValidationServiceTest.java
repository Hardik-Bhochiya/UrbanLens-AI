package com.urbanlens;

import com.urbanlens.common.ApiException;
import com.urbanlens.common.ErrorCode;
import com.urbanlens.evidence.config.StorageProperties;
import com.urbanlens.evidence.service.ImageValidationService;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ImageValidationServiceTest {
    private static final UUID COMPLAINT_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");

    @Test
    void validatesRealPngAndJpegByContentAndSanitizesFilename() throws Exception {
        var props = defaultProps(5_000_000L, 4000, 4000);
        var service = new ImageValidationService(props);

        byte[] png = encodeImage(320, 240, "png");
        var validatedPng = service.validate(COMPLAINT_ID,
                new MockMultipartFile("file", "../../evil\\photo.png", "text/plain", png));
        assertThat(validatedPng.mediaType()).isEqualTo("image/png");
        assertThat(validatedPng.originalFilename()).isEqualTo("photo.png");
        assertThat(validatedPng.objectKey()).startsWith("complaints/" + COMPLAINT_ID + "/").endsWith(".png");
        assertThat(validatedPng.widthPx()).isEqualTo(320);
        assertThat(validatedPng.heightPx()).isEqualTo(240);
        assertThat(validatedPng.sha256Hash()).hasSize(32);
        assertThat(validatedPng.exif().present()).isFalse();

        byte[] jpeg = encodeImage(300, 250, "jpg");
        var validatedJpeg = service.validate(COMPLAINT_ID,
                new MockMultipartFile("file", "pothole.wrongext", "application/octet-stream", jpeg));
        assertThat(validatedJpeg.mediaType()).isEqualTo("image/jpeg");
        assertThat(validatedJpeg.objectKey()).endsWith(".jpg");
    }

    @Test
    void rejectsSpoofedExtensionEmptyOversizedAndTooLargeDimensions() throws Exception {
        var service = new ImageValidationService(defaultProps(100_000L, 250, 250));

        // Plain text disguised with .jpg extension and image/jpeg Content-Type.
        var fake = new MockMultipartFile("file", "fake.jpg", "image/jpeg",
                "not actually an image".getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> service.validate(COMPLAINT_ID, fake))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).response().error().code())
                        .isEqualTo(ErrorCode.INVALID_IMAGE));

        // Empty file.
        var empty = new MockMultipartFile("file", "empty.png", "image/png", new byte[0]);
        assertThatThrownBy(() -> service.validate(COMPLAINT_ID, empty))
                .isInstanceOf(ApiException.class);

        // Corrupt PNG header.
        byte[] corrupt = new byte[] { (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x01 };
        assertThatThrownBy(() -> service.validate(COMPLAINT_ID,
                new MockMultipartFile("file", "bad.png", "image/png", corrupt)))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).response().error().code())
                        .isEqualTo(ErrorCode.INVALID_IMAGE));

        // Dimensions exceed configured max (250x250).
        byte[] tooWide = encodeImage(300, 200, "png");
        assertThatThrownBy(() -> service.validate(COMPLAINT_ID,
                new MockMultipartFile("file", "wide.png", "image/png", tooWide)))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).response().error().code())
                        .isEqualTo(ErrorCode.INVALID_IMAGE));

        // File size exceeds configured max.
        var tinyLimitService = new ImageValidationService(defaultProps(50L, 1000, 1000));
        byte[] png = encodeImage(100, 100, "png");
        assertThatThrownBy(() -> tinyLimitService.validate(COMPLAINT_ID,
                new MockMultipartFile("file", "big.png", "image/png", png)))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    var api = (ApiException) ex;
                    assertThat(api.status()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE);
                    assertThat(api.response().error().code()).isEqualTo(ErrorCode.PAYLOAD_TOO_LARGE);
                });
    }

    static byte[] encodeImage(int width, int height, String format) throws Exception {
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        var out = new ByteArrayOutputStream();
        ImageIO.write(image, format, out);
        return out.toByteArray();
    }

    private static StorageProperties defaultProps(long maxBytes, int maxW, int maxH) {
        return new StorageProperties("local", "", "", "", "urbanlens-evidence", "./target/test-evidence",
                maxBytes, maxW, maxH, 200, 200, 5, Duration.ofMinutes(5), Duration.ofDays(7), 2000.0);
    }
}
