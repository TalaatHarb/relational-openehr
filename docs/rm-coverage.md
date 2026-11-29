# Reference Model coverage

This inventory describes the schema actually implemented, targeting
[openEHR RM 1.1.0](https://specifications.openehr.org/releases/RM/Release-1.1.0/).
It is a storage mapping, not a declaration of openEHR conformance. The numbered
XML files under `src/main/resources/db/changelog` are the source of truth.

## Classification

| Classification | Meaning |
| --- | --- |
| **Relational (R)** | A named column, foreign key, or child-table mapping exists. This does not imply full RM validation. Scalar query projections can be relational even when the authoritative object is a payload. |
| **Payload-only (P)** | The object/attribute is intentionally retained as canonical JSON or a metadata definition, without a complete relational decomposition. The writer must supply it; no serialization or validation code is included. |
| **Derived (D)** | The value can be reconstructed from stored rows or is an RM function rather than independent state. Derivation is described below; no stored procedure or automatic projection maintenance is implied. |
| **Unsupported (U)** | There is no dedicated implementation of the stated behavior or standalone model. Being able to put arbitrary text in a CLOB is not itself model support. |

Most objects have **mixed** coverage. A relational identity plus a payload is
not the same as a fully relational model. Optional `oe_locatable.rm_payload` can
preserve a complete subtree, but omitted payload-only attributes are not
reconstructed automatically. Payloads and projections must be written together
in a transaction and kept consistent by the writer.

## Metadata, common structures and EHR

| Model / attributes | R: stored mapping | P: retained object details | D / U |
| --- | --- | --- | --- |
| Archetype metadata | `oe_archetype`: archetype ID, RM type/version, ADL version, language, concept, source URI | `definition`: full ADL document | U: parsing, validation, CKM download/revision synchronization |
| Template metadata | `oe_template`: storage key, template ID/version, root archetype FK, format | `definition`: full OPT or other declared format | U: template compilation and archetype conformance checking |
| LOCATABLE | `oe_locatable`: storage ID, parent FK, EHR FK, RM type, node ID, display name, UID, archetype/template references, RM version, attribute name, ordinal | `name_payload` for coded/rich names; `feeder_audit`; optional complete `rm_payload` | D: paths/child collections; `archetype_path` is a writer-maintained cache, not a generated column |
| ARCHETYPED | Archetype ID, template key and RM version on `oe_locatable` | Other details, if present, in the enclosing `rm_payload` | U: validation of archetype identifiers/versions and template compatibility |
| EHR | `oe_ehr`: storage key, RM UID, system ID, lexical creation time | No full-EHR payload column | D: owned compositions, contributions and status snapshots from their owner FKs; U: current-status/directory resolver |
| EHR_STATUS | `oe_ehr_status`: locatable/EHR FKs, queryable/modifiable flags; `other_details` as a child ITEM_STRUCTURE when supplied | `subject` as PARTY_SELF | U: interpreting flags as an authorization or query policy |
| EHR_ACCESS | Locatable identity can use `rm_type = 'EHR_ACCESS'`; no subtype table | Complete object in `oe_locatable.rm_payload` | U: access-control settings interpretation, consent and ACL enforcement |
| COMPOSITION | `oe_composition`: locatable/EHR FKs, language, territory, category code/display | `composer` as PARTY_PROXY | D: content via SECTION/ENTRY and containment; U: category/context/cardinality validation |
| EVENT_CONTEXT | `oe_event_context`: composition FK, lexical start/end time, location, setting code/display | `health_care_facility`, `other_context` | Participations are R in `oe_participation`; U: interval validation and visit grouping across compositions |
| SECTION | `oe_section`: locatable FK, composition FK | Optional enclosing locatable payload | D: nested `items` via parent/attribute/ordinal |
| PARTY_PROXY, PARTY_SELF, PARTY_IDENTIFIED, PARTY_RELATED | No proxy table; optional local demographic joins are separate from these proxies | Subject/composer/provider/performer fields in their owning objects | U: resolving an external patient identifier/MRN to an EHR |
| OBJECT_ID family, CODE_PHRASE, OBJECT_REF / PARTY_REF / LOCATABLE_REF | Selected UID, terminology and code strings; explicit local FKs where declared | Full reference/identifier objects in their owning payloads; folder-item references and link targets retained separately | U: identifier grammar validation, terminology lookup and external-reference resolution |
| FEEDER_AUDIT / FEEDER_AUDIT_DETAILS | No dedicated tables | `oe_locatable.feeder_audit` | U: feeder identity reconciliation |

Metadata `definition` columns hold ADL/OPT documents, not canonical RM JSON.
Clinical payload columns hold canonical JSON as text. JSON shape, syntax and
type are not checked by the database.

## Clinical content and data structures

Every subtype row requires its corresponding `oe_locatable` row. Child
structures use `parent_id`, the RM `attribute_name`, and zero-based `ordinal`.
Their presence and RM attribute/cardinality correctness remain writer concerns.

| Model / attributes | R: stored mapping | P: retained object details | D / U |
| --- | --- | --- | --- |
| ENTRY / CARE_ENTRY common fields | `oe_entry`: composition FK, entry discriminator, language, encoding; `other_participations` in `oe_participation` | Subject, provider, workflow ID, guideline ID | R: `protocol` child ITEM_STRUCTURE; U: mandatory child validation and owner/composition agreement beyond the constraints listed below |
| OBSERVATION | `oe_entry.entry_type = 'OBSERVATION'`; HISTORY children under `data` and optional `state` | Remaining complete details in optional locatable payload | U: ensuring that a `data` history exists and matches the archetype |
| EVALUATION | `oe_entry.entry_type = 'EVALUATION'`; `data` child ITEM_STRUCTURE | Remaining details in optional locatable payload | U: ensuring that `data` exists |
| INSTRUCTION | `oe_entry.entry_type = 'INSTRUCTION'`; expiry-time string; ACTIVITY child rows | Required narrative DV_TEXT; optional workflow definition (`wf_definition` in RM) | U: workflow execution and expiry interpretation |
| ACTION | `oe_entry.entry_type = 'ACTION'`; lexical completion time; `description` child ITEM_STRUCTURE | Required ISM_TRANSITION; optional INSTRUCTION_DETAILS | U: transition legality and instruction/activity resolution |
| ADMIN_ENTRY | `oe_entry.entry_type = 'ADMIN_ENTRY'`; `data` child ITEM_STRUCTURE | Remaining details in optional locatable payload | U: mandatory data/cardinality validation |
| GENERIC_ENTRY | Shared `oe_entry` row; `data` child ITEM_TREE | Remaining details in optional locatable payload | It inherits CONTENT_ITEM, not ENTRY: language, encoding and subject are not required |
| HISTORY | `oe_history`: locatable FK, observation-entry FK, origin, period/duration lexical projections | Additional DV_DATE_TIME/DV_DURATION properties in the complete locatable payload | R: `events` children and optional `summary` ITEM_STRUCTURE |
| POINT_EVENT / INTERVAL_EVENT | `oe_event`: history FK, event discriminator, lexical time, interval width, sample count | Interval math-function DV_CODED_TEXT; additional temporal properties in the full payload | R: `data` and optional `state` ITEM_STRUCTURE children; U: time arithmetic |
| ITEM_TREE / ITEM_LIST / ITEM_TABLE / ITEM_SINGLE | `oe_item_structure`: locatable FK and discriminator | Optional complete locatable payload | D: ordered items, rows and columns from containment; U: enforcing the different structures' cardinalities |
| CLUSTER | `oe_cluster`: locatable FK | Optional complete locatable payload | D: ordered items from containment |
| ELEMENT | `oe_element`: locatable FK, exclusive value FK or null-flavour code/display | `null_reason`; rich null-flavour details can be retained in the locatable payload | U: checking the RM/terminology meaning of null reasons/flavours |
| ACTIVITY | `oe_activity`: locatable FK, instruction FK, action archetype identifier | Timing DV_PARSABLE | R: `description` child ITEM_STRUCTURE; U: executing or validating timing expressions |
| PARTICIPATION | `oe_participation`: exactly one entry/context owner, ordinal | Performer proxy, function, optional mode and time interval | U: validating participation function/mode codes |
| ISM_TRANSITION / INSTRUCTION_DETAILS | No subtype tables | `oe_entry.ism_transition` / `instruction_details` | U: state-machine behavior and workflow validation |

## Data values

`oe_data_value` has a required `rm_type` and authoritative
`canonical_payload`. There are **no separate DV subtype tables**. Optional
projections below are R; all additional attributes are P. The database does not
check that the discriminator, payload and projections agree.

| DATA_VALUE family | R: available projection columns | P: details without dedicated columns |
| --- | --- | --- |
| DV_TEXT / DV_CODED_TEXT | `text_value`, `terminology_id`, `code_string` | Formatting, hyperlinks, mappings, language/encoding, rich terminology identifiers |
| DV_BOOLEAN | `boolean_value` | Full canonical object |
| DV_QUANTITY / DV_COUNT | `magnitude`, `units`, `precision_value` where applicable | Accuracy, magnitude status, units display/system, reference ranges, normal status |
| DV_PROPORTION | Optional magnitude projection | Numerator, denominator, proportion kind and exact representation |
| DV_ORDINAL / DV_SCALE | Optional numeric projection and coded symbol projections | Complete ordered value/symbol definition |
| DV_DATE / DV_TIME / DV_DATE_TIME / DV_DURATION | `temporal_value`: original lexical value | Precision/accuracy, normal/reference properties |
| DV_URI / DV_EHR_URI | `uri_value` | Full canonical object |
| DV_IDENTIFIER | No dedicated issuer/assigner/ID/type columns | Entire identifier |
| DV_INTERVAL | No relational bounds | Lower/upper values, inclusion and unbounded flags |
| DV_PARSABLE | No dedicated formalism column | Value and formalism |
| DV_MULTIMEDIA | No dedicated binary table | Content or external URI, media type, compression/integrity information, thumbnails |
| DV_STATE | No dedicated state table | Coded state and terminal flag |

`magnitude` is `decimal(38,12)` and cannot represent every RM number exactly.
Do not silently round authoritative values to fit it; retain the exact object
in the payload and omit a projection when it cannot be represented. Temporal
strings retain offsets and partial precision; lexical sorting is not general
chronological sorting. Multimedia bytes belong in canonical JSON's encoding,
not arbitrary binary bytes in a text column.

## Versioning, demographics and exchange

| Model / attributes | R: stored mapping | P: retained object details | D / U |
| --- | --- | --- | --- |
| CONTRIBUTION | `oe_contribution`: storage ID, UID, optional EHR FK | Audit details | D: versions from contribution FK; U: validating atomic RM contributions |
| AUDIT_DETAILS | No dedicated audit table | Contribution `audit`, version `commit_audit`, attestation `audit` | U: audit semantic validation and indexed committal-time queries |
| VERSIONED_OBJECT | `oe_versioned_object`: storage ID, UID, optional EHR FK, object type, lexical creation time | Owner reference | D: version count and IDs by grouping/querying `oe_version`; U: current/latest/trunk resolver |
| ORIGINAL_VERSION / IMPORTED_VERSION | `oe_version`: object/contribution FKs, version UID/type, predecessor UID, optional local data FK, lifecycle code | Complete canonical version including imported original version, signature and merge ancestry; commit audit | U: immutable snapshots, branch/tree validation, signing and imported-version reconciliation |
| ATTESTATION | `oe_attestation`: version FK, pending flag | Audit, reason, attested view, proof, item paths | U: signature verification |
| FOLDER / LINK | Locatable folder identity; ordered `oe_folder_item` rows; link source FK and target URI | Folder item OBJECT_REF, link meaning/type | D: subfolders from containment; U: validating/resolving target references |
| PERSON / ORGANISATION / GROUP / AGENT / ROLE | `oe_party`: locatable FK, party discriminator | Type DV_TEXT, languages, role references, performer reference, validity interval, reverse relationships | D: RM `type()` from the locatable name; `type_value` is a writer-maintained copy, not a generated expression |
| PARTY_IDENTITY | `oe_party_identity`: party FK and required details ITEM_STRUCTURE FK | Optional complete locatable payload | U: identity matching/deduplication |
| CONTACT / ADDRESS | `oe_contact`: party FK; `oe_address`: contact FK and required details FK | Contact validity interval | D: address/identity details from child structures |
| PARTY_RELATIONSHIP | `oe_party_relationship`: source party FK, optional local target FK | Required target PARTY_REF, validity interval | R: optional details child; D: relationship type from name; U: local-target/reference agreement |
| CAPABILITY | `oe_capability`: ROLE FK, required credentials ITEM_STRUCTURE FK | Validity interval | U: credential validation and permission enforcement |
| EXTRACT | `oe_extract`: locatable FK, lexical creation time, system ID, sequence number | Request identifier, optional specification, full canonical extract (including participations) | U: creating/delivering extracts from a request |
| EXTRACT_CHAPTER / EXTRACT_ENTITY_CHAPTER | `oe_extract_chapter`: locatable FK, extract FK | Entity association in `entity_identifier` and full chapter payload; RM `extract_id_key` must be preserved in the payload | U: entity-key interpretation/validation |
| EXTRACT_ITEM / X_VERSIONED_OBJECT variants | `oe_extract_content`: chapter FK, content type, ordinal, optional local versioned-object FK | Full content payload, including extract-item locatable attributes and exchange version structures | U: filtering, assembling, validating or importing an extract |
| EXTRACT_FOLDER / generic extract content | No normalized extract-folder tree | Enclosing extract/chapter/content payloads | U: relational folder navigation inside extracts |
| EXTRACT_REQUEST / EXTRACT_ACTION_REQUEST / EXTRACT_UPDATE_SPEC and synchronization workflows | No dedicated tables | No standalone storage contract; embedding JSON somewhere is not dedicated support | U: request persistence, scheduling, manifests, incremental exchange and synchronization |
| Authored-resource management / terminology-service interfaces | No dedicated standalone model/service implementation | Archetype/template definition documents may include resource metadata | U: resource lifecycle management and terminology service behavior |

Version UID/predecessor strings are not parsed. A predecessor may be external
or absent locally, so it is deliberately not a local FK. A deleted version may
have no local `data_id`. A list of composition rows includes historical
snapshots; a lifecycle code is not a "current version" flag.

## Derived values and functions

These are derivable, not database-maintained behaviors:

| Value | Derivation / limitation |
| --- | --- |
| Ordered child collections | Select `oe_locatable` by parent and RM attribute, order by ordinal. Positions need not be contiguous. |
| Containment path / ancestors | Traverse `parent_id`; construct RM path predicates from node IDs and names. Cached `archetype_path` is supplied by the writer. General cycle detection remains external. |
| EHR composition/contribution collections | Select by EHR FK. Apply an application-level version-selection policy before presenting current clinical data. |
| VERSIONED_OBJECT version IDs/count | Select/count `oe_version` by `versioned_object_id`. No revision-history or latest-version view is supplied. |
| PARTY / PARTY_RELATIONSHIP `type()` | Derived from the inherited locatable name. The party `type_value` copy must be kept consistent by writers. |
| Tabular/list presentation of ITEM structures | Reconstruct the containment tree and honor attributes/ordinals; no SQL pivot or RM `as_*()` implementation is supplied. |

## Integrity: implemented versus still external

Migrations `032` and `033` add constraints without changing the original 32
changesets. They validate existing rows; incompatible data stops the upgrade.
They never silently renumber siblings, change ownership or repair RM types.

| Enforced by the database | Extent |
| --- | --- |
| Basic references and identity | Primary keys, declared FKs and unique RM UIDs/template ID-version pairs from the initial migrations |
| Ordered containment | A child must name a nonblank attribute; `(parent_id, attribute_name, ordinal)` is unique; ordinals are nonnegative; direct self-parenting is rejected |
| Parent/EHR agreement | When the child has a non-null `ehr_id` and a parent, the parent must have the same non-null EHR. SQL composite-FK null semantics mean a child with a null EHR is not checked by this FK |
| Root EHR/type agreement | COMPOSITION and EHR_STATUS rows must match their locatable row's EHR and RM type |
| Shared-table subtype agreement | ENTRY, EVENT, ITEM_STRUCTURE and PARTY discriminators must equal their locatable RM type |
| Typed owners | HISTORY belongs to an OBSERVATION, ACTIVITY to an INSTRUCTION, CAPABILITY to a ROLE |
| Selected RM invariants | Required instruction narrative/action time and transition; interval-event width/math function; positive sample counts; valid extract sequence; exactly one participation owner; element value XOR null flavour |

New constant discriminator columns (`rm_type` on composition/status,
`owner_entry_type` on history/activity, `owner_party_type` on capability) have
defaults and CHECK constraints. They enable portable composite FKs without
triggers and are **schema implementation details**, not additional RM attributes.
Writers can omit them from INSERT statements.

Still **unsupported at the database layer**:

* Mandatory subtype rows and exact types for other fixed-type tables, such as
  CLUSTER, ELEMENT, SECTION, HISTORY and demographic detail tables.
* General containment-cycle detection, allowed parent/attribute combinations,
  required children, minimum/maximum cardinalities and null-EHR containment
  classification.
* Agreement between an entry/section's composition FK and its containment
  ancestry; version/contribution/data EHR agreement; template/archetype
  compatibility; local reference/payload agreement.
* Payload syntax/types, terminology membership, projection synchronization,
  temporal ordering, version immutability and latest-version selection.

These remain writer/validator responsibilities. Foreign keys and unique
constraints are not an authorization boundary or a complete RM validator.
Patient-level ACLs, AQL/REST APIs and automatic CKM ingestion are also outside
the migration project's scope.

## Upgrading an existing database

Back up first. Check sibling positions before applying `032`:

```sql
SELECT parent_id, attribute_name, ordinal, COUNT(*) AS duplicates
FROM oe_locatable
WHERE parent_id IS NOT NULL
GROUP BY parent_id, attribute_name, ordinal
HAVING COUNT(*) > 1;
```

Also check for direct self-parents, blank child attribute names, mismatched
non-null EHR ownership, mismatched shared-table discriminators, and histories,
activities or capabilities with the wrong owner subtype. Fix these through the
owning application's validation process; do not disable checks to force an
upgrade. Constraint names in migration errors identify the violated rule.

The original default ordinal is zero: applications inserting more than one
child under the same attribute must now explicitly allocate distinct ordinals.
Demographic trees with null EHR IDs and independent roots are still supported.
Concurrency requires transaction-safe ordinal allocation and handling unique
constraint violations; `MAX(ordinal) + 1` alone is not safe.

Rolling back only `032`-`034` removes the added checks, discriminator columns
and indexes while preserving pre-existing model data. A full rollback removes
the model tables and their data. MySQL DDL is not fully transactional: inspect
partial failures before retrying.
