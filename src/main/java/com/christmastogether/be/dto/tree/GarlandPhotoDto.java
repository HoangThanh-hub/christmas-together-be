package com.christmastogether.be.dto.tree;

import com.christmastogether.be.entity.Photo;
import java.time.Instant;

public record GarlandPhotoDto(
        Long id,
        String imageUrl,
        String caption,
        Integer width,
        Integer height,
        Integer displayOrder,
        TreeOwnerDto owner,
        Instant createdAt
) {

    public static GarlandPhotoDto from(Photo photo) {
        return new GarlandPhotoDto(
                photo.getId(),
                photo.getImageUrl(),
                photo.getCaption(),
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
