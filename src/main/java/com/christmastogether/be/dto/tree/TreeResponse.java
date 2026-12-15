package com.christmastogether.be.dto.tree;

import java.util.List;

public record TreeResponse(
        TreeInfoDto tree,
        List<OrnamentSummaryDto> ornaments,
        boolean hasMoreOrnaments,
        List<CardSummaryDto> cards,
        boolean hasMoreCards,
        List<GarlandPhotoDto> garlandPhotos,
        boolean hasMoreGarlandPhotos
) {
}
