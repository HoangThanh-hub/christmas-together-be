package com.christmastogether.be.dto.card;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CardRequest(
        @NotBlank(message = "Mẫu thiệp không được để trống")
        @Size(max = 50, message = "Mã mẫu thiệp tối đa 50 ký tự")
        String templateCode,

        @Size(max = 120, message = "Tiêu đề thiệp tối đa 120 ký tự")
        String title,

        @NotBlank(message = "Nội dung lời chúc không được để trống")
        @Size(max = 2000, message = "Nội dung lời chúc tối đa 2000 ký tự")
        String content,

        @Size(max = 100, message = "Tên người gửi tối đa 100 ký tự")
        String senderName,

        Long photoId,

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
