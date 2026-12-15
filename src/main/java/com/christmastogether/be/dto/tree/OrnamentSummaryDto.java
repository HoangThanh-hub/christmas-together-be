package com.christmastogether.be.dto.tree;

import com.christmastogether.be.entity.DesignMode;
import com.christmastogether.be.entity.MaterialType;
import com.christmastogether.be.entity.Ornament;
import java.time.Instant;

public record OrnamentSummaryDto(
        Long id,
        DesignMode designMode,
        String presetCode,
        String primaryColor,
        String accentColor,
        String pattern,
        MaterialType materialType,
        String message,
        CoordinatesDto coordinates,
        TreeOwnerDto owner,
        Instant createdAt
) {

    public static OrnamentSummaryDto from(Ornament ornament) {
        return new OrnamentSummaryDto(
                ornament.getId(),
                ornament.getDesignMode(),
                ornament.getPresetCode(),
                ornament.getPrimaryColor(),
                ornament.getAccentColor(),
                ornament.getPattern(),
                ornament.getMaterialType(),
                ornament.getMessage(),
                new CoordinatesDto(
                        ornament.getPositionX(),
                        ornament.getPositionY(),
                        ornament.getPositionZ(),
                        ornament.getNormalX(),
                        ornament.getNormalY(),
                        ornament.getNormalZ()
                ),
                new TreeOwnerDto(
                        ornament.getUser().getId(),
                        ornament.getUser().getDisplayName()
                ),
                ornament.getCreatedAt()
        );
    }
}
