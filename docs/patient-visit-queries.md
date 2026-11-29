# Patient-visit query patterns

These examples operate on **already selected composition snapshots** and
resolved EHR IDs. There is no separate visit/encounter aggregation table,
patient-MRN lookup, current-version view or authorization implementation.
Multiple compositions may belong to one real visit; an EVENT_CONTEXT alone
does not identify that grouping.

`:ehr_id`, `:composition_id`, `:parent_id`, `:archetype_id` and `:node_id` denote
bound parameters. Replace them with JDBC `?` placeholders when using prepared
statements. Apply access control and a version-selection policy before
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

The composite keys on locatable `(id, rm_type)` / `(id, ehr_id)`, entry
`(id, entry_type)` and party `(id, party_type)` primarily support integrity
FKs. They are not additional clinical search features. Original indexes remain
in place; assess overlapping prefixes and write/storage cost with representative
data before changing deployed indexes.

## 1. Find the patient's event-composition snapshots

```sql
SELECT c.id, n.name_value, x.start_time, x.end_time, x.location
FROM oe_composition c
JOIN oe_locatable n ON n.id = c.id
LEFT JOIN oe_event_context x ON x.composition_id = c.id
WHERE c.ehr_id = :ehr_id
  AND c.category_code = '433';
```

Category `433` represents event compositions, not a visit ID. The new
patient/category index narrows candidates; the existing unique context key
supports the join. This query does not pick latest versions or chronologically
sort mixed-offset time strings.

## 2. Locate an archetyped clinical object for the patient

```sql
SELECT n.id, n.rm_type, n.name_value, n.template_key
FROM oe_locatable n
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
request. As documented in the coverage inventory, the database does not yet
prove that this owner FK agrees with the full containment ancestry.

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

## Deliberate limitations

* No chronological index was added over `start_time`, `time_value` or
  `temporal_value`: these retain partial precision and original offsets. A
  normalized UTC projection and precision policy are needed before reliable
  time-range queries can be indexed.
* Payload-only patient identifiers, audit timestamps, transitions, interval
  bounds and instruction timing cannot be efficiently queried through these
  indexes. Typed, maintained projections would be separate schema work.
* Patient/allergy/medication/problem lists depend on the chosen archetypes and
  templates, coding systems and active/current-version policies. The schema
  does not seed a universal identifier or status predicate for those lists.
* These are intended access paths, not a performance guarantee. H2 tests
  exercise the queries and ordering; realistic volume, `EXPLAIN` plans and
  workload measurements are still needed before tuning or setting latency
  expectations.
