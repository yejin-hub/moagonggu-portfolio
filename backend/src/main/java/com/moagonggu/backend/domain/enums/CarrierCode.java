package com.moagonggu.backend.domain.enums;

import java.util.Set;

public enum CarrierCode {
    CJ_LOGISTICS,
    HANJIN,
    LOTTE,
    KOREA_POST,
    LOGEN,
    OTHER,
    CU_POST,
    GS_POSTBOX;

    private static final Set<CarrierCode> HOME_CARRIERS = Set.of(
        CJ_LOGISTICS, HANJIN, LOTTE, KOREA_POST, LOGEN, OTHER
    );

    public boolean supports(com.moagonggu.backend.domain.enums.DeliveryMethod method) {
        if (method == DeliveryMethod.CU_HALF) return this == CU_POST;
        if (method == DeliveryMethod.GS_HALF) return this == GS_POSTBOX;
        return method == DeliveryMethod.HOME && HOME_CARRIERS.contains(this);
    }
}
