package com.christmastogether.be.dto.card;

import com.christmastogether.be.dto.tree.CoordinatesDto;
import com.christmastogether.be.dto.tree.TreeOwnerDto;
import com.christmastogether.be.entity.GreetingCard;
import java.time.Instant;

public record CardDetailDto(
        Long id,
        String templateCode,
        String title,
        String content,
        String senderName,
        Long photoId,
        String photoUrl,
        CoordinatesDto coordinates,
        TreeOwnerDto owner,
        Instant createdAt,
        Instant updatedAt
) {

    public static CardDetailDto from(GreetingCard card) {
        Long photoId = card.getPhoto() != null ? card.getPhoto().getId() : null;
        String photoUrl = card.getPhoto() != null ? card.getPhoto().getImageUrl() : null;

        return new CardDetailDto(
                card.getId(),
                card.getTemplateCode(),
                card.getTitle(),
                card.getContent(),
                card.getSenderName(),
                photoId,
                photoUrl,
                new CoordinatesDto(
                        card.getPositionX(),
                        card.getPositionY(),
                        card.getPositionZ(),
                        card.getNormalX(),
                        card.getNormalY(),
                        card.getNormalZ()
                ),
                new TreeOwnerDto(
                        card.getUser().getId(),
                        card.getUser().getDisplayName()
                ),
                card.getCreatedAt(),
                card.getUpdatedAt()
        );
    }
}
