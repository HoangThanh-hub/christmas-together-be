package com.christmastogether.be.dto.photo;

import com.christmastogether.be.dto.tree.TreeOwnerDto;
import com.christmastogether.be.entity.Photo;
import com.christmastogether.be.entity.PhotoUsageType;
import java.time.Instant;

public record PhotoDto(
        Long id,
        PhotoUsageType usageType,
        String imageUrl,
        String caption,
        String mimeType,
        Long fileSize,
        Integer width,
        Integer height,
        Integer displayOrder,
        TreeOwnerDto owner,
        Instant createdAt
) {

    public static PhotoDto from(Photo photo) {
        return new PhotoDto(
                photo.getId(),
                photo.getUsageType(),
                photo.getImageUrl(),
                photo.getCaption(),
                photo.getMimeType(),
                photo.getFileSize(),
                photo.getWidth(),
                photo.getHeight(),
                photo.getDisplayOrder(),
                new TreeOwnerDto(
                        photo.getUser().getId(),
                        photo.getUser().getDisplayName()
                ),
                photo.getCreatedAt()
        );
    }
}
