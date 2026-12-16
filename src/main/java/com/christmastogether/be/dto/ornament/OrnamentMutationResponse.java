package com.christmastogether.be.dto.ornament;

import com.christmastogether.be.dto.tree.OrnamentSummaryDto;

public record OrnamentMutationResponse(
        OrnamentSummaryDto ornament,
        Long syncVersion
) {
}
