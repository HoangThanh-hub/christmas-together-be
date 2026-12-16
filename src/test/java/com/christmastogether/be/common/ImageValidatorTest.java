package com.christmastogether.be.common;

import com.christmastogether.be.exception.BusinessException;
import com.christmastogether.be.exception.ErrorCode;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ImageValidatorTest {

    // WebP lossless (VP8L) 1x1 pixel hợp lệ chuẩn RIFF/WEBP
    private static final byte[] VALID_1X1_WEBP = new byte[] {
            0x52, 0x49, 0x46, 0x46, 0x1A, 0x00, 0x00, 0x00,
            0x57, 0x45, 0x42, 0x50, 0x56, 0x50, 0x38, 0x4C,
            0x0D, 0x00, 0x00, 0x00, 0x2F, 0x00, 0x00, 0x00,
            0x10, 0x07, 0x10, 0x11, 0x11, (byte) 0x88, (byte) 0x88, (byte) 0xFE,
            0x07, 0x00
    };

    @Test
    void shouldValidateRealJpegPngAndWebpImages() throws Exception {
        byte[] jpegBytes = createImageBytes("jpg", 32, 24);
        ImageValidator.ValidatedImage jpeg = ImageValidator.validate(
                new MockMultipartFile("file", "tree.jpg", "application/octet-stream", jpegBytes),
                ImageValidator.DEFAULT_MAX_FILE_SIZE_BYTES
        );
        assertEquals("image/jpeg", jpeg.mimeType());
        assertEquals("jpg", jpeg.extension());
        assertEquals(32, jpeg.width());
        assertEquals(24, jpeg.height());

        byte[] pngBytes = createImageBytes("png", 40, 20);
        ImageValidator.ValidatedImage png = ImageValidator.validate(
                new MockMultipartFile("file", "card.png", "image/png", pngBytes),
                ImageValidator.DEFAULT_MAX_FILE_SIZE_BYTES
        );
        assertEquals("image/png", png.mimeType());
        assertEquals("png", png.extension());
        assertEquals(40, png.width());
        assertEquals(20, png.height());

        ImageValidator.ValidatedImage webp = ImageValidator.validate(
                new MockMultipartFile("file", "photo.webp", "image/webp", VALID_1X1_WEBP),
                ImageValidator.DEFAULT_MAX_FILE_SIZE_BYTES
        );
        assertEquals("image/webp", webp.mimeType());
        assertEquals("webp", webp.extension());
        assertEquals(1, webp.width());
        assertEquals(1, webp.height());
    }

    @Test
    void shouldRejectEmptyOversizedSvgGifSpoofedAndCorruptedFiles() throws Exception {
        // File rỗng
        assertValidationError(new MockMultipartFile("file", "empty.png", "image/png", new byte[0]));

        // Quá 5MB (giới hạn test 100 bytes)
        byte[] pngBytes = createImageBytes("png", 16, 16);
        BusinessException sizeEx = assertThrows(BusinessException.class, () ->
                ImageValidator.validate(
                        new MockMultipartFile("file", "big.png", "image/png", pngBytes),
                        10L
                ));
        assertEquals(ErrorCode.VALIDATION_ERROR, sizeEx.getErrorCode());

        // Giả mạo MIME type bằng SVG
        assertValidationError(new MockMultipartFile(
                "file", "fake.jpg", "image/jpeg",
                "<svg xmlns=\"http://www.w3.org/2000/svg\"></svg>".getBytes(StandardCharsets.UTF_8)
        ));

        // Giả mạo MIME type bằng GIF
        assertValidationError(new MockMultipartFile(
                "file", "anim.png", "image/png",
                "GIF89a\u0001\u0000\u0001\u0000".getBytes(StandardCharsets.ISO_8859_1)
        ));

        // Magic bytes JPEG nhưng dữ liệu hỏng
        assertValidationError(new MockMultipartFile(
                "file", "broken.jpg", "image/jpeg",
                new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x00, 0x01, 0x02 }
        ));
    }

    @Test
    void shouldRejectImageExceedingPixelLimit() throws Exception {
        // 5001 x 5001 = 25,010,001 pixels > MAX_TOTAL_PIXELS (25,000,000)
        byte[] hugePng = createImageBytes("png", 5001, 5001);
        BusinessException ex = assertThrows(BusinessException.class, () ->
                ImageValidator.validate(
                        new MockMultipartFile("file", "huge.png", "image/png", hugePng),
                        ImageValidator.DEFAULT_MAX_FILE_SIZE_BYTES
                ));
        assertEquals(ErrorCode.VALIDATION_ERROR, ex.getErrorCode());
    }

    private void assertValidationError(MockMultipartFile file) {
        BusinessException ex = assertThrows(BusinessException.class, () ->
                ImageValidator.validate(file, ImageValidator.DEFAULT_MAX_FILE_SIZE_BYTES));
        assertEquals(ErrorCode.VALIDATION_ERROR, ex.getErrorCode());
    }

    private byte[] createImageBytes(String format, int width, int height) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.RED);
        g.fillRect(0, 0, width, height);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, format, out);
        return out.toByteArray();
    }
}
