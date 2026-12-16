package com.christmastogether.be.dto.ornament;

import com.christmastogether.be.entity.DesignMode;
import com.christmastogether.be.entity.MaterialType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record OrnamentRequest(
        @NotNull(message = "Loại thiết kế không được để trống")
        DesignMode designMode,

        @Size(max = 50, message = "Mã mẫu tối đa 50 ký tự")
        String presetCode,

        @NotBlank(message = "Màu chính không được để trống")
        @Size(max = 20, message = "Màu chính tối đa 20 ký tự")
        @Pattern(regexp = "^#([A-Fa-f0-9]{6}|[A-Fa-f0-9]{3})$", message = "Màu chính phải là mã hex hợp lệ")
        String primaryColor,

        @Size(max = 20, message = "Màu phụ tối đa 20 ký tự")
        @Pattern(regexp = "^$|^#([A-Fa-f0-9]{6}|[A-Fa-f0-9]{3})$", message = "Màu phụ phải là mã hex hợp lệ")
        String accentColor,

        @Size(max = 50, message = "Họa tiết tối đa 50 ký tự")
        String pattern,

        @NotNull(message = "Chất liệu không được để trống")
        MaterialType materialType,

        @Size(max = 300, message = "Lời nhắn tối đa 300 ký tự")
        String message,

        @NotNull(message = "Tọa độ X không được để trống")
        Double positionX,

        @NotNull(message = "Tọa độ Y không được để trống")
        Double positionY,

        @NotNull(message = "Tọa độ Z không được để trống")
        Double positionZ,

        @NotNull(message = "Vector pháp tuyến X không được để trống")
        Double normalX,

        @NotNull(message = "Vector pháp tuyến Y không được để trống")
        Double normalY,

        @NotNull(message = "Vector pháp tuyến Z không được để trống")
        Double normalZ
) {
}
