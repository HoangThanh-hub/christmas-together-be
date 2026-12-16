package com.christmastogether.be.common;

import com.christmastogether.be.exception.BusinessException;
import com.christmastogether.be.exception.ErrorCode;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import org.springframework.web.multipart.MultipartFile;

/**
 * Xác thực tệp ảnh bằng magic bytes và giải mã ảnh thực tế (JPEG, PNG, WEBP),
 * không tin tưởng Content-Type hay đuôi file do client gửi lên.
 */
public final class ImageValidator {

    public static final long DEFAULT_MAX_FILE_SIZE_BYTES = 5L * 1024L * 1024L;
    public static final int MAX_WIDTH = 8192;
    public static final int MAX_HEIGHT = 8192;
    public static final long MAX_TOTAL_PIXELS = 25_000_000L;

    private ImageValidator() {
    }

    public static ValidatedImage validate(MultipartFile file, long maxFileSizeBytes) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Tệp ảnh không được để trống");
        }

        if (file.getSize() > maxFileSizeBytes) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Dung lượng ảnh vượt quá giới hạn cho phép (tối đa 5MB)");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Không thể đọc dữ liệu tệp ảnh");
        }

        if (bytes.length == 0) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Tệp ảnh không được để trống");
        }

        if (bytes.length > maxFileSizeBytes) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Dung lượng ảnh vượt quá giới hạn cho phép (tối đa 5MB)");
        }

        DetectedFormat format = detectFormatByMagicBytes(bytes);
        BufferedImage decoded = decodeImage(bytes);

        int width = decoded.getWidth();
        int height = decoded.getHeight();
        if (width <= 0 || height <= 0 || width > MAX_WIDTH || height > MAX_HEIGHT) {
            throw new BusinessException(
                    ErrorCode.VALIDATION_ERROR,
                    "Kích thước ảnh vượt quá giới hạn cho phép (tối đa 8192x8192)"
            );
        }

        long totalPixels = (long) width * height;
        if (totalPixels > MAX_TOTAL_PIXELS) {
            throw new BusinessException(
                    ErrorCode.VALIDATION_ERROR,
                    "Tổng số điểm ảnh vượt quá giới hạn cho phép (tối đa 25MP)"
            );
        }

        return new ValidatedImage(
                bytes,
                format.mimeType(),
                format.extension(),
                (long) bytes.length,
                width,
                height
        );
    }

    private static DetectedFormat detectFormatByMagicBytes(byte[] bytes) {
        // JPEG: FF D8 FF
        if (bytes.length >= 3
                && (bytes[0] & 0xFF) == 0xFF
                && (bytes[1] & 0xFF) == 0xD8
                && (bytes[2] & 0xFF) == 0xFF) {
            return new DetectedFormat("image/jpeg", "jpg");
        }

        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if (bytes.length >= 8
                && (bytes[0] & 0xFF) == 0x89
                && bytes[1] == 0x50
                && bytes[2] == 0x4E
                && bytes[3] == 0x47
                && bytes[4] == 0x0D
                && bytes[5] == 0x0A
                && bytes[6] == 0x1A
                && bytes[7] == 0x0A) {
            return new DetectedFormat("image/png", "png");
        }

        // WEBP: "RIFF" (0..3) + "WEBP" (8..11)
        if (bytes.length >= 12
                && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') {
            return new DetectedFormat("image/webp", "webp");
        }

        throw new BusinessException(
                ErrorCode.VALIDATION_ERROR,
                "Định dạng ảnh không được hỗ trợ. Chỉ chấp nhận JPEG, PNG hoặc WEBP"
        );
    }

    private static BufferedImage decodeImage(byte[] bytes) {
        try (ByteArrayInputStream in = new ByteArrayInputStream(bytes)) {
            BufferedImage image = ImageIO.read(in);
            if (image == null) {
                throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Tệp ảnh không hợp lệ hoặc bị hỏng");
            }
            return image;
        } catch (BusinessException ex) {
            throw ex;
        } catch (IOException | RuntimeException ex) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Tệp ảnh không hợp lệ hoặc bị hỏng");
        }
    }

    private record DetectedFormat(String mimeType, String extension) {
    }

    public record ValidatedImage(
            byte[] bytes,
            String mimeType,
            String extension,
            long fileSize,
            int width,
            int height
    ) {
    }
}
