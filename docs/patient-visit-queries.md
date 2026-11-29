# Patient-visit query patterns

These examples operate on **current complete composition snapshots** and
resolved EHR IDs. `oe_current_composition` excludes superseded, incomplete and
deleted heads. There is no separate visit/encounter aggregation table,
patient-MRN lookup or authorization implementation.
Multiple compositions may belong to one real visit; an EVENT_CONTEXT alone
does not identify that grouping.

`:ehr_id`, `:composition_id`, `:parent_id`, `:archetype_id` and `:node_id` denote
bound parameters. Replace them with JDBC `?` placeholders when using prepared
statements. Apply access control before
displaying patient data. Do not equate every historical composition with a
current clinical document.

## Index coverage

| Pattern | Index / key | Status |
| --- | --- | --- |
| Patient compositions by category | `oe_composition(ehr_id, category_code)` / `ix_composition_ehr_category` | Added in `034` |
| Patient archetype instances | `oe_locatable(ehr_id, archetype_id)` / `ix_locatable_ehr_archetype` | Added in `034` |
| Known child node under a structure | `oe_locatable(parent_id, archetype_node_id)` / `ix_locatable_parent_node` | Added in `034` |
| Render children in RM attribute order | Unique `(parent_id, attribute_name, ordinal)` / `uq_locatable_position` | Added in `032`; both integrity and ordered-access support |
| Clinical entries within a composition | `oe_entry(composition_id, entry_type)` / `ix_entry_composition` | Existing |
| Context for a selected composition | Unique `oe_event_context(composition_id)` | Existing |
| Observation history/events | `oe_history(entry_id)`, `oe_event(history_id)` | Existing |
| Values by clinical code | `oe_data_value(terminology_id, code_string)` | Existing; values must still be scoped through the patient's selected graph |
| Numeric value filtering | `oe_data_value(rm_type, magnitude)` | Existing; units must be interpreted, not compared as interchangeable numbers |
| Current linear head / competing successor | Unique `oe_version(versioned_object_id, revision)` | Added in `036` |
| Visit chronology | `oe_event_context(start_time_utc, composition_id)` / `ix_context_start_utc` | Added in `037` |
| Chronological events in a history | `oe_event(history_id, event_time_utc)` / `ix_event_history_utc` | Added in `037` |
| Visit actions by time | `oe_entry(composition_id, entry_type, action_time_utc)` / `ix_action_visit_utc` | Added in `037` |
| Date-time value filters | `oe_data_value(rm_type, temporal_utc)` / `ix_value_temporal_utc` | Added in `037` |
| Actions for an activity / patient state | `oe_action_instruction(activity_id,id)` and `(ehr_id,state_code)` | Added in `038`; status view still requires latest-action selection |

The composite keys on locatable `(id, rm_type)` / `(id, ehr_id)`, entry
`(id, entry_type)` and party `(id, party_type)` primarily support integrity
FKs. They are not additional clinical search features. Original indexes remain
in place; assess overlapping prefixes and write/storage cost with representative
data before changing deployed indexes.

## 1. Find the patient's event-composition snapshots

```sql
SELECT c.id, n.name_value, x.start_time, x.start_time_utc, x.start_time_status,
       x.end_time, x.location
FROM oe_current_composition c
JOIN oe_locatable n ON n.id = c.id
LEFT JOIN oe_event_context x ON x.composition_id = c.id
WHERE c.ehr_id = :ehr_id
  AND c.category_code = '433'
  AND x.start_time_utc <= :cutoff_utc
ORDER BY x.start_time_utc;
```

Category `433` represents event compositions, not a visit ID. The new
patient/category index narrows candidates; the existing unique context key
supports the join. The UTC predicate sorts mixed offsets correctly and
deliberately excludes times without exact projections. Use a separate query
on `start_time_status` to present unresolved/partial-time records rather than
silently treating them as absent from the chart.

## 2. Locate an archetyped clinical object for the patient

```sql
SELECT n.id, n.rm_type, n.name_value, n.template_key
FROM oe_locatable n
JOIN oe_current_composition c ON c.id = n.root_id
WHERE n.ehr_id = :ehr_id
  AND n.archetype_id = :archetype_id;
```

The writer must populate `archetype_id` on archetype roots and EHR ownership
on the objects to be searched. Descendants commonly have node IDs such as
`at0004`, not their own archetype ID. Archetype searches do not replace
template/archetype validation or an ancestor traversal.

## 3. List observations, assessments or orders within a selected snapshot

```sql
SELECT e.id, e.entry_type, n.name_value
FROM oe_entry e
JOIN oe_locatable n ON n.id = e.id
WHERE e.composition_id = :composition_id
  AND e.entry_type IN ('OBSERVATION', 'EVALUATION', 'INSTRUCTION', 'ACTION');
```

This reuses the existing composition/type index. The composition ID must come
from an authorized, version-aware selection, not directly from an untrusted
request. Guards and composite FKs enforce that this owner matches the actual
containment root, including entries nested inside sections.

## 4. Render ordered fields or traverse down a clinical structure

```sql
SELECT n.id, n.rm_type, n.name_value, n.ordinal,
       e.null_flavour_code, e.null_flavour_value,
       v.rm_type AS value_type, v.canonical_payload
FROM oe_locatable n
LEFT JOIN oe_element e ON e.id = n.id
LEFT JOIN oe_data_value v ON v.id = e.value_id
WHERE n.parent_id = :parent_id
  AND n.attribute_name = 'items'
ORDER BY n.ordinal;
```

The unique containment-position index supports this access path and prevents
ambiguous sibling ordering. A null value join may mean a CLUSTER (recurse into
it), or an ELEMENT with a null flavour; do not display both as an unknown
measurement. For other collections use their RM attribute, such as `content`,
`events`, `data` or `description`.

## 5. Fetch a known measurement node

```sql
SELECT n.id, n.name_value, v.magnitude, v.units, v.canonical_payload
FROM oe_locatable n
JOIN oe_element e ON e.id = n.id
JOIN oe_data_value v ON v.id = e.value_id
WHERE n.parent_id = :parent_id
  AND n.archetype_node_id = :node_id;
```

The parent/node index supports node lookup. Resolve the parent through the
chosen patient's composition -> entry -> history -> event -> item structure
graph first. Node IDs are only meaningful within an archetype context and are
not globally unique. A matching node may repeat, so do not assume one result.
For long-term trends, follow version policy and normalize units/time before
combining measurements.

## 6. Query measurement trends chronologically

Resolve the correct archetype-relative event/value nodes rather than assuming
that a node ID is globally meaningful:

```sql
SELECT ev.event_time_utc, v.magnitude, v.units, v.canonical_payload
FROM oe_current_composition c
JOIN oe_entry e ON e.composition_id = c.id AND e.entry_type = 'OBSERVATION'
JOIN oe_locatable observation ON observation.id = e.id
JOIN oe_history h ON h.entry_id = e.id
JOIN oe_event ev ON ev.history_id = h.id
JOIN oe_locatable tree ON tree.parent_id = ev.id AND tree.attribute_name = 'data'
JOIN oe_locatable field ON field.parent_id = tree.id
JOIN oe_element el ON el.id = field.id
JOIN oe_data_value v ON v.id = el.value_id AND v.rm_type = 'DV_QUANTITY'
WHERE c.ehr_id = :ehr_id
  AND observation.archetype_id = :archetype_id
  AND field.archetype_node_id = :node_id
  AND ev.event_time_utc <= :cutoff_utc
ORDER BY ev.event_time_utc;
```

### UTC and precision contract

`037` maintains the following pairs on INSERT/UPDATE, including raw SQL writes:

| Lexical field | Derived UTC / status fields |
| --- | --- |
| Context `start_time`, `end_time` | `start_time_utc`, `start_time_status`; `end_time_utc`, `end_time_status` |
| History `origin` | `origin_utc`, `origin_time_status` |
| Event `time_value` | `event_time_utc`, `event_time_status` |
| Entry `action_time` | `action_time_utc`, `action_time_status` |
| DV_DATE_TIME `temporal_value` | `temporal_utc`, `temporal_time_status` |

`EXACT` requires extended ISO `YYYY-MM-DDTHH:mm:ss[.fraction]Z` or an explicit
`+/-HH:mm` offset, with at most six fractional digits. UTC columns are
timezone-naive `datetime(6)` values representing UTC. JDBC writers/readers
should bind/read `LocalDateTime` in UTC, independent of the session timezone.
Complete supported timestamps with invalid calendar/offset values are rejected.

| Status | UTC projection / interpretation |
| --- | --- |
| `EXACT` | Normalized instant; original lexical text remains unchanged |
| `PARTIAL` | Null; a recognized partial lexical shape, not an invented midnight |
| `UNZONED` | Null; a full local timestamp without an assumed timezone |
| `SUBMICROSECOND` | Null; seven-to-nine fractional digits are retained without rounding/truncation |
| `UNSUPPORTED_FORMAT` | Null; other lexical representations, including compact ISO forms, require external interpretation |
| `ABSENT` | Null; optional source is null |
| `NOT_APPLICABLE` | Null; data-value RM type is not DV_DATE_TIME |

Statuses describe projection eligibility, not full RM/ISO validation. They do
not validate calendar semantics of unprojected values. Never use `COALESCE(utc,
guessed_timestamp)` to turn uncertain dates into known instants. Databases
recompute derived fields, so callers cannot replace an exact projection with
an arbitrary timestamp.

## 7. Review medication/lab order progress

```sql
SELECT instruction_id, activity_id, state_code, action_id, action_time_utc
FROM oe_care_order_status
WHERE ehr_id = :ehr_id;
```

An INSTRUCTION owns ACTIVITY rows. Actions can occur in later compositions:
`oe_action_instruction` links a local ACTION to that instruction/activity and
requires the same EHR, correct types and an exactly projectable action time.
The complete `ism_transition` / `instruction_details` payloads remain
authoritative; the writer must keep the link and `state_code` projection
consistent with them.

The view uses current instruction/action compositions and the chronologically
latest linked action. An activity without an action displays initial state
`524`; scenarios exercise active `245`, completed `532`, and cancelled `528`.
Timestamp ties use action storage ID as a deterministic tie-breaker, not a
clinical precedence rule. This is query support, not an ISM execution engine,
prescribing system or validator of permitted transitions.

Correcting an instruction creates new activity storage IDs. Reconciliation
with previous actions requires application logic/successor action snapshots;
the view does not guess cross-version activity identity. External instruction
references remain payload-only. Pending/planned state here does not interpret
expiry or timing expressions.

## Deliberate limitations

* Lexical `start_time`, `time_value` and `temporal_value` are not chronological
  keys. Use the UTC projections, and explicitly account for unprojected values.
* Payload-only patient identifiers, audit timestamps, full transitions, interval
  bounds and instruction timing cannot be efficiently queried through these
  indexes. Only the documented UTC and local action-link projections are added.
* Patient/allergy/medication/problem lists depend on the chosen archetypes and
  templates, coding systems and active/current-version policies. The schema
  does not seed a universal identifier or status predicate for those lists.
* These are intended access paths, not a performance guarantee. H2 tests
  exercise the queries and ordering; realistic volume, `EXPLAIN` plans and
  workload measurements are still needed before tuning or setting latency
  expectations.

## Executable visit scenarios

`src/test/java/net/talaatharb/openehr/PatientVisitScenarioTest.java` runs actual
prepared SQL queries against H2 **file** databases created by the complete
Spring Boot/Liquibase migration runner. It does not mock a database or create
an alternative test schema. These tests always use temporary H2 databases,
independently of the optional server-test environment variables.

| Patient | History reviewed | New observations | Recorded evaluation/diagnosis |
| --- | --- | --- | --- |
| Chronic care | Two earlier visits with diabetes/hypertension assessments and blood-pressure/HbA1c trends | Systolic blood pressure and HbA1c | Clinician-entered type 2 diabetes assessment |
| Routine checkup | Earlier respiratory-illness and routine-examination assessments, blood pressure and pulse | Systolic blood pressure and pulse | Routine health examination |
| Pregnancy follow-up | Earlier antenatal assessments at 12 and 20 weeks, maternal pressure and fetal heart-rate trends | Blood pressure, gestational age at 28 weeks and fetal heart rate | Pregnancy follow-up assessment |

Each test seeds **all three patients in the same database**, using the same
measurement archetypes and node IDs where applicable. It then:

1. Resolves the selected patient's public EHR UID to its separate storage key.
2. Queries history with a clinical-event-time cutoff and verifies exact prior
   diagnoses, assessment notes, values, units and canonical value payloads.
3. Excludes an explicitly superseded snapshot through the production
   `oe_current_composition` view and compares UTC projections.
4. Stores a new composition/context, observation histories/events/values,
   diagnosis EVALUATION with coded diagnosis and narrative assessment, and a
   contribution/version in one transaction.
5. Reads the new chart within that transaction while a separate connection
   still sees only committed history at the same event-time cutoff.
6. Commits, closes and reopens the database connection, verifies the complete
   updated chart and entry types, and confirms the other patients are unchanged.

These are synthetic **storage/workflow fixtures**, not diagnostic algorithms or
clinical recommendations. Diagnosis codes use the explicitly local `local.test`
terminology; archetype/template definitions and version/audit payloads are
minimal test fixtures, not CKM content or RM conformance examples. Measurement
and coded-diagnosis payloads, their projections and the assessment text are
checked after reading the chart back.

Additional cases exercise draft owner/type rejection, immutable corrections,
removal of a mistaken measurement through a successor snapshot, deletion
tombstones without historical fallback, and two synchronized concurrent writers
with exactly one successful edit. Mixed-offset ordering, partial/unzoned values,
microsecond precision and invalid complete timestamps are checked separately.
Medication/laboratory scenarios record pending, active and completed/cancelled
actions, prove rollback/session visibility, and reject cross-patient links.
All scenarios include step/action logging.

These queries show **current corrected knowledge filtered by clinical event
time**, not what was known at a historical commit time. Branches/merges are
unsupported by the local history policy. External patient identity matching,
authorization, terminology validation and clinical reasoning remain external.
The separate `ArchetypeFixtureTest` validates original ADL/OPT2/RM payload
fixtures with Archie; it does not upgrade the minimal workflow fixtures into
full RM conformance examples or add validation to production writes.

### Spring Data repository scenarios

`RepositoryPatientVisitScenarioTest` reuses the JDBC suite's immutable clinical
fixtures, but all setup writes and chart reads go through JPA entities and Spring
Data repositories, without test-side SQL or `EntityManager` queries.
Repositories exist for every mapped table, including the composite folder-item
key.

`CompositionRepository.findCurrentByEhrIdAndStartedOnOrBefore` implements the
same complete-live-head policy in JPQL and applies an inclusive UTC cutoff.
Pass the selected IDs to `EntryRepository.findAssessmentsInCompositions` and
`DataValueRepository.findMeasurementsInCompositions`; both also constrain the
EHR to reject mismatched-patient requests. Their typed projections retain event
times, codes, notes, units, numeric values and canonical payloads. These child
queries read explicitly selected snapshots; they do not independently choose
current versions or implement authorization.

The three visit cases retain the ten-step logs, shared-patient isolation,
superseded-version exclusion and clinical-event-time assertions. An independent
`REQUIRES_NEW` read transaction verifies uncommitted changes are invisible.
After commit, each case closes and restarts the application on the same H2 file
before checking the persisted chart. Separate cases reject historical fallback
after incomplete/deleted heads and verify repository composite-ID lookup.
The tests also use a non-UTC Hibernate JDBC timezone to exercise UTC bindings.

They are discovered by the existing `mvn verify` H2 CI jobs on Windows/Linux,
always use temporary H2 files, and do not consume `TEST_DB_*` server settings.
Fixture payloads remain storage/workflow examples, not full RM conformance
fixtures or clinical recommendations.

### Transactional service scenarios

`VisitServiceScenarioTest` runs the same three clinical fixture sets through
`VisitService` and `VisitHistoryService`. Each service write assigns IDs,
flushes the complete graph, and inserts VERSION last within one transaction.
Corrections replace the full snapshot and require the expected head UID;
deletions append a tombstone. An EHR-scoped object lock serializes service
writers, with an additional locking head read to obtain current revisions.
Stale edits raise `StaleVersionException`; cross-patient operations fail.

The suite checks clinical chart readback and application restart, current-head
replacement/deletion, unchanged other-patient charts, a late injected VERSION
failure with all repository row counts unchanged, outer-transaction rollback,
independent-reader visibility, and two competing corrections with exactly one
winner. It also checks required EHR flags, invalid precision/metadata/JSON,
stable tied-time pagination, inclusive bounds, event cutoffs, and explicit
production OPT2 validation with the original ADL fixtures.

Use `VisitHistoryService.history(ehrId, since, through, page, size)` for
`Slice<VisitSummary>` pages (zero-based; sizes 1-100), ordered by UTC visit start
then composition ID. `chart` accepts the same interval/page plus a `ChartQuery`
to select one measurement archetype/node and one coded assessment/note layout.
Its projections are restricted to that page's immutable composition IDs and
the same EHR. The interval filters visit start, while measurements additionally
honor the upper event-time cutoff. New page requests can observe new commits;
there is no count query or cross-request snapshot guarantee.

The builder creates a narrow workflow graph, not arbitrary archetype-driven RM.
Optional full entry payloads require registered OPT2_JSON, are validated before
writes, and must agree with the supported projections. Omitted payloads leave
only relational/workflow validation; a referenced composition template is not
a full composition validation boundary. Caller authorization/consent and
terminology services remain the responsibility of a hosting application.
No REST server, schema changes, or PostgreSQL/MySQL execution is introduced.
