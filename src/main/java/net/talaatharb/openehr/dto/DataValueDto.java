package net.talaatharb.openehr.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class DataValueDto {

    private String id;

    private String rmType;

    private String canonicalPayload;

    private String textValue;

    private BigDecimal magnitude;

    private String units;

    private Integer precisionValue;

    private String terminologyId;

    private String codeString;

    private String temporalValue;

    private Boolean booleanValue;

    private String uriValue;

    private LocalDateTime temporalUtc;

    private String temporalTimeStatus;
}
