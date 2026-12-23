package com.barkwalk.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

class StorageServiceTest {

    @TempDir
    Path tempDir;

    private StorageService storageService;

    @BeforeEach
    void setUp() throws Exception {
        storageService = new StorageService(
                "barkwalk-docs", 15, tempDir.toString(), "test-signing-secret");
    }

    // Détecte JPEG même avec mauvais type MIME.
    @Test
    void storeImage_detectsJpegDespiteWrongContentType() throws Exception {
        MockMultipartFile file =
                new MockMultipartFile("file", "x.bin", "application/octet-stream", jpegBytes(8, 8));

        StoredImage stored = storageService.storeImage("profiles/1", file);

        assertThat(stored.contentType()).isEqualTo("image/jpeg");
        assertThat(stored.storageKey()).endsWith(".jpg");
        assertThat(tempDir.resolve(stored.storageKey())).exists();
    }

    // Détecte PNG ; WebP n'est plus un format d'upload accepté.
    @Test
    void storeImage_detectsPngAndRejectsWebp() throws Exception {
        StoredImage pngStored = storageService.storeImage(
                "profiles/1", new MockMultipartFile("f", "a.txt", "text/plain", pngBytes(8, 8)));
        assertThat(pngStored.contentType()).isEqualTo("image/png");

        byte[] webp = new byte[] {
            0x52, 0x49, 0x46, 0x46, 0x00, 0x00, 0x00, 0x00, 0x57, 0x45, 0x42, 0x50, 0x01
        };
        assertThatThrownBy(() -> storageService.storeImage(
                        "profiles/1", new MockMultipartFile("f", "a.txt", "image/jpeg", webp)))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> {
                    ResponseStatusException rse = (ResponseStatusException) ex;
                    assertThat(rse.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(rse.getReason()).isEqualTo("Formats acceptés : JPEG, PNG");
                });
    }

    @Test
    void storeImageBytes_detectsJpeg() throws Exception {
        StoredImage stored = storageService.storeImageBytes("walks/1/promo", jpegBytes(8, 8));
        assertThat(stored.contentType()).isEqualTo("image/jpeg");
        assertThat(tempDir.resolve(stored.storageKey())).exists();
    }

    @Test
    void storeImage_stripsGpsExifFromJpeg() throws Exception {
        byte[] withGps = jpegWithGpsExif(jpegBytes(12, 10));
        assertThat(indexOf(withGps, "GPS".getBytes(StandardCharsets.US_ASCII))).isGreaterThanOrEqualTo(0);

        StoredImage stored = storageService.storeImage(
                "profiles/1", new MockMultipartFile("f", "geo.jpg", "image/jpeg", withGps));
        byte[] saved = Files.readAllBytes(tempDir.resolve(stored.storageKey()));
        assertThat(indexOf(saved, "Exif".getBytes(StandardCharsets.US_ASCII))).isEqualTo(-1);
        assertThat(indexOf(saved, "GPS".getBytes(StandardCharsets.US_ASCII))).isEqualTo(-1);
        assertThat(ImageIO.read(tempDir.resolve(stored.storageKey()).toFile())).isNotNull();
    }

    // Refuse les fichiers avec signature d'image inconnue.
    @Test
    void storeImage_rejectsUnknownMagic() {
        byte[] junk = "not-an-image".getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> storageService.storeImage(
                        "profiles/1", new MockMultipartFile("f", "a.jpg", "image/jpeg", junk)))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    // Refuse les images trop volumineuses.
    @Test
    void storeImage_rejectsOversize() {
        byte[] huge = new byte[5 * 1024 * 1024 + 1];
        huge[0] = (byte) 0xFF;
        huge[1] = (byte) 0xD8;
        huge[2] = (byte) 0xFF;
        assertThatThrownBy(() -> storageService.storeImage(
                        "profiles/1", new MockMultipartFile("f", "a.jpg", "image/jpeg", huge)))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    // Réduit une image trop grande à une taille compatible.
    @Test
    void storeImage_downscalesOversizedJpeg() throws Exception {
        StoredImage stored = storageService.storeImage(
                "walks/1/promo", new MockMultipartFile("f", "big.jpg", "image/jpeg", jpegBytes(2400, 1800)));
        BufferedImage saved = ImageIO.read(tempDir.resolve(stored.storageKey()).toFile());
        assertThat(saved).isNotNull();
        assertThat(Math.max(saved.getWidth(), saved.getHeight())).isLessThanOrEqualTo(1600);
        assertThat(saved.getWidth()).isEqualTo(1600);
        assertThat(saved.getHeight()).isEqualTo(1200);
    }

    @Test
    void loadMedia_servesCatalogThumb() throws Exception {
        StoredImage stored = storageService.storeImage(
                "walks/1/promo", new MockMultipartFile("f", "big.jpg", "image/jpeg", jpegBytes(1600, 1200)));
        StorageService.ServedMedia media = storageService.loadMedia(stored.storageKey(), 640);
        BufferedImage thumb = ImageIO.read(new java.io.ByteArrayInputStream(media.bytes()));
        assertThat(thumb).isNotNull();
        assertThat(Math.max(thumb.getWidth(), thumb.getHeight())).isEqualTo(640);
        assertThat((long) media.bytes().length).isLessThan(Files.size(tempDir.resolve(stored.storageKey())));
    }

    // Enregistre un PDF et le sert sans le traiter comme une image.
    @Test
    void storeDocument_keepsPdfBytes() throws Exception {
        byte[] pdf = "%PDF-1.4\n1 0 obj\n<<>>\nendobj\n%%EOF\n".getBytes(StandardCharsets.US_ASCII);
        StoredImage stored = storageService.storeDocument(
                "dogs/1/documents", new MockMultipartFile("file", "vaccin.pdf", "application/pdf", pdf));
        assertThat(stored.contentType()).isEqualTo("application/pdf");
        assertThat(stored.storageKey()).endsWith(".pdf");
        StorageService.ServedMedia media = storageService.loadMedia(stored.storageKey(), 640);
        assertThat(media.contentType()).isEqualTo("application/pdf");
        assertThat(media.bytes()).isEqualTo(pdf);
    }

    // Refuse les tentatives de traversée de répertoires.
    @Test
    void resolveSafe_rejectsPathTraversal() {
        assertThatThrownBy(() -> storageService.loadAsResource("../secret.txt"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    // Génère une URL média stable et valide dans la fenêtre.
    @Test
    void publicMediaUrl_isStableAndValidWithinWindow() {
        String url1 = storageService.publicMediaUrl("profiles/1/photo.jpg");
        String url2 = storageService.publicMediaUrl("profiles/1/photo.jpg");
        assertThat(url1).isEqualTo(url2);
        assertThat(url1).startsWith("/api/media/profiles/1/photo.jpg?exp=");
        assertThat(url1).contains("&sig=");
        long exp = Long.parseLong(url1.replaceAll(".*exp=(\\d+).*", "$1"));
        String sig = url1.replaceAll(".*sig=([0-9a-f]+).*", "$1");
        storageService.assertValidMediaSignature("profiles/1/photo.jpg", exp, sig);
    }

    @Test
    void sign_separatesStorageKeyFromExpiry() {
        assertThat(storageService.sign("a", 11)).isNotEqualTo(storageService.sign("a1", 1));
    }

    // Une signature média n'est jamais une signature de vignette web.
    @Test
    void signWebThumb_usesDistinctDomainFromMedia() {
        assertThat(storageService.signWebThumb("profiles/1/photo.jpg", 11))
                .isNotEqualTo(storageService.sign("profiles/1/photo.jpg", 11));
    }

    // Rejette une signature media expirée.
    @Test
    void publicMediaUrl_rejectsExpiredSignature() {
        long exp = Instant.now().getEpochSecond() - 30;
        String sig = storageService.sign("profiles/1/photo.jpg", exp);
        assertThatThrownBy(() -> storageService.assertValidMediaSignature("profiles/1/photo.jpg", exp, sig))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    private static byte[] jpegBytes(int w, int h) throws Exception {
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "jpg", out);
        return out.toByteArray();
    }

    private static byte[] pngBytes(int w, int h) throws Exception {
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    // JPEG minimal + APP1 Exif contenant un IFD GPS (fixture sans donnée personnelle réelle).
    private static byte[] jpegWithGpsExif(byte[] jpeg) {
        byte[] exif = gpsExifPayload();
        int app1Len = exif.length + 2;
        byte[] out = new byte[jpeg.length + 4 + exif.length];
        out[0] = jpeg[0];
        out[1] = jpeg[1];
        out[2] = (byte) 0xFF;
        out[3] = (byte) 0xE1;
        out[4] = (byte) ((app1Len >> 8) & 0xFF);
        out[5] = (byte) (app1Len & 0xFF);
        System.arraycopy(exif, 0, out, 6, exif.length);
        System.arraycopy(jpeg, 2, out, 6 + exif.length, jpeg.length - 2);
        return out;
    }

    private static byte[] gpsExifPayload() {
        // "Exif\0\0" + TIFF LE + IFD0 (GPS pointer) + GPS IFD with ASCII "GPS"
        byte[] payload = new byte[] {
            'E', 'x', 'i', 'f', 0, 0,
            'I', 'I', 0x2A, 0x00,
            0x08, 0x00, 0x00, 0x00,
            0x01, 0x00,
            0x25, (byte) 0x88, 0x04, 0x00, 0x01, 0x00, 0x00, 0x00, 0x1A, 0x00, 0x00, 0x00,
            0x00, 0x00, 0x00, 0x00,
            0x01, 0x00,
            0x01, 0x00, 0x02, 0x00, 0x04, 0x00, 0x00, 0x00, 'G', 'P', 'S', 0x00,
            0x00, 0x00, 0x00, 0x00
        };
        return payload;
    }

    private static int indexOf(byte[] data, byte[] needle) {
        outer:
        for (int i = 0; i <= data.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (data[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return i;
        }
        return -1;
    }
}
