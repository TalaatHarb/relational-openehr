package net.talaatharb.openehr.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class ActionInstructionDto {

    private String id;

    private String instructionId;

    private String activityId;

    private String ehrId;

    private String stateCode;

    private String actionType = "ACTION";

    private String instructionType = "INSTRUCTION";
}
