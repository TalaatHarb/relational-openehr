package net.talaatharb.openehr.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "oe_party_identity")
public class PartyIdentityEntity {

    @Id
    @Column(name = "id", length = 36, nullable = false)
    private String id;

    @Column(name = "party_id", length = 36, nullable = false)
    private String partyId;

    @Column(name = "details_id", length = 36, nullable = false)
    private String detailsId;
}
