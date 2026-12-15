package com.christmastogether.be.dto.tree;

import com.christmastogether.be.entity.GreetingCard;
import java.time.Instant;

public record CardSummaryDto(
        Long id,
        String templateCode,
        String title,
        String senderName,
        Long photoId,
        String photoUrl,
        CoordinatesDto coordinates,
        TreeOwnerDto owner,
        Instant createdAt
) {

    public static CardSummaryDto from(GreetingCard card) {
        Long photoId = card.getPhoto() != null ? card.getPhoto().getId() : null;
        String photoUrl = card.getPhoto() != null ? card.getPhoto().getImageUrl() : null;

        return new CardSummaryDto(
                card.getId(),
                card.getTemplateCode(),
                card.getTitle(),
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
                card.getCreatedAt()
        );
    }
}
