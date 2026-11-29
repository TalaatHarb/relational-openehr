# relational-openehr

A Java 21 / Maven migration-only application using Spring Boot 4 and Liquibase.
It creates an openEHR-oriented relational persistence schema on **H2 file**,
**PostgreSQL**, or **MySQL 8.0.16+** (enforced CHECK constraints required).
There is no web server: startup applies pending migrations, closes the connection
pool, and exits. Connection and migration failures produce a nonzero exit.

## Run

Requires JDK 21+ and Maven 3.6.3+.

```powershell
mvn --batch-mode --no-transfer-progress verify
java -jar target\relational-openehr-0.1.0-SNAPSHOT.jar
```

By default this creates `data\openehr.mv.db`, relative to the working directory.
The directory is created by H2 and ignored by Git. Subsequent runs validate
checksums and apply only new changesets. Keep the XML paths, IDs and contents
immutable after deployment; add a new numbered migration to evolve the schema.

PostgreSQL (provision the database and an appropriately privileged user first):

```powershell
$env:DB_URL = "jdbc:postgresql://localhost:5432/openehr"
$env:DB_USERNAME = "openehr"
$env:DB_PASSWORD = "<your-password>"
java -jar target\relational-openehr-0.1.0-SNAPSHOT.jar
```

MySQL:

```powershell
$env:DB_URL = "jdbc:mysql://localhost:3306/openehr?sslMode=VERIFY_IDENTITY"
$env:DB_USERNAME = "openehr"
$env:DB_PASSWORD = "<your-password>"
java -jar target\relational-openehr-0.1.0-SNAPSHOT.jar
```

Use your deployment's TLS/certificate settings for remote databases. Create a
MySQL database using `utf8mb4` and a case-sensitive collation if identifier case
must be significant. Database/user provisioning is deliberately outside these
migrations. The migration user needs DDL privileges; runtime writers should use
a separate, restricted account. No credentials or clinical data are seeded.

## Configuration

All Spring Boot configuration can be overridden with environment variables or
command-line arguments; no Java/XML edits or build profiles are needed to switch
databases. The driver is inferred from the JDBC URL, and all three are packaged.

| Environment variable | Default / purpose |
| --- | --- |
| `DB_URL` | `jdbc:h2:file:./data/openehr;DB_CLOSE_ON_EXIT=FALSE` |
| `DB_USERNAME` | `sa` |
| `DB_PASSWORD` | Empty (local H2 only) |
| `DB_POOL_SIZE` | `2` |
| `DB_CONNECTION_TIMEOUT` | `30000` milliseconds |
| `LIQUIBASE_ENABLED` | `true`; setting false deliberately skips migrations |
| `LIQUIBASE_CHANGE_LOG` | `classpath:db/changelog/db.changelog-master.xml` |
| `LOG_LEVEL` | `INFO` |
| `OPENEHR_SERVICE_SYSTEM_ID` | `relational-openehr`; creating-system component of service-generated version UIDs (1-64 letters, digits, dots, underscores or hyphens) |

Standard overrides such as `SPRING_DATASOURCE_URL`,
`SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`,
`SPRING_DATASOURCE_DRIVER_CLASS_NAME`, `SPRING_LIQUIBASE_CHANGE_LOG`,
`SPRING_LIQUIBASE_DEFAULT_SCHEMA`, `SPRING_LIQUIBASE_LIQUIBASE_SCHEMA`,
`SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE` and `LOGGING_LEVEL_ROOT` are also
supported. A standard property override takes precedence over its short alias.
For a non-default PostgreSQL schema, provision it and set both the JDBC
`currentSchema` URL parameter and the Liquibase schema settings consistently.
On Unix shells, use `export DB_URL='...'` instead of PowerShell's `$env:DB_URL`.
Do not commit passwords or pass them on a shared machine's command line.

## JPA entities, repositories, DTOs and mappers

The sample persistence model covers all **34 application tables** under
`net.talaatharb.openehr`:

| Package | Contents |
| --- | --- |
| `entity` | One JPA entity per table, Lombok getters/setters/no-argument constructors, and `FolderItemId` for the composite `(folder_id, ordinal)` key |
| `repository` | One Spring Data `JpaRepository` per entity, patient/current-visit query methods, and typed assessment/measurement projections |
| `dto` | Matching Lombok POJOs with the same property names and Java types |
| `mapper` | One Spring MapStruct mapper per entity/DTO pair, plus shared configuration and single/list mapping methods |
| `service` | Transactional visit creation/correction/deletion, bounded chart reads, and explicit OPT2/RM validation |

Inject a mapper such as `DataValueMapper` into a Spring-managed caller. Within
an application-managed transaction, map and persist a populated DTO:

```java
DataValueEntity entity = dataValueMapper.toEntity(dto);
DataValueEntity saved = dataValueRepository.saveAndFlush(entity);
DataValueDto stored = dataValueMapper.toDto(saved);
```

These are deliberately **flat row models**: foreign keys remain scalar IDs,
not lazy associations or nested DTO graphs. Shared LOCATABLE/subtype primary
keys must be assigned explicitly. There are no cascades or automatic UUIDs.
Flush dependencies before referencing them, and flush the complete draft graph
before persisting its VERSION last. Do not rely on ORM batching to infer scalar
foreign-key insert ordering. The existing database guards still reject updates
to sealed snapshots; corrections require new rows and a successor version.
Use a single outer Spring transaction for the whole graph. `saveAndFlush` flushes
but does not commit that transaction. Assigned IDs can cause Spring Data to
merge, so use the **returned entity** for generated values rather than assuming
the input object became managed.

`EhrRepository.findByUidValue` resolves a public EHR UID.
`CompositionRepository.findCurrentByEhrIdAndStartedOnOrBefore` selects complete
live heads through an inclusive UTC cutoff, excluding superseded versions and
never falling back after an incomplete/deleted head.
`EntryRepository.findAssessmentsInCompositions` and
`DataValueRepository.findMeasurementsInCompositions` read selected snapshots
with explicit EHR, archetype and node filters, returning immutable typed query
results. Select authorized current composition IDs first; these lower-level
queries intentionally also support explicitly selected historical snapshots.
`VersionRepository` supports local data/head lookups; `FolderItemRepository`
uses `FolderItemId`, not a scalar string.

Root IDs, revisions, fixed discriminator defaults and UTC/status projections
are database-owned, non-insertable/non-updatable fields. Hibernate `@Generated`
refreshes them after the relevant inserts/updates; use the mapped entity after
flushing when returning a DTO. Values supplied in DTOs for those fields do not
override the database. UTC projections use direct JDBC `LocalDateTime` binding
to avoid timezone shifts. Lexical RM times remain `String`, quantities use
`BigDecimal`, and nullable scalar values use wrapper types.

Large payloads are `String` fields using JDBC text binding rather than LOB
locators. MapStruct copies these strings without interpreting JSON/ADL. Mapping
has compile-time errors for unmapped source or target properties; Maven
configures Lombok, its MapStruct binding and the MapStruct annotation processor.
Lombok is excluded from the executable jar.

Liquibase remains the only schema owner: `spring.jpa.hibernate.ddl-auto=none`.
Do not use Hibernate `create`, `create-drop` or `update` against this schema.
The runner still migrates and exits. Injectable services are described below;
there is no web endpoint or universal RM graph serializer.
The current-version/order-status views remain SQL query projections, not
writable entities. H2 JPA integration checks cover the real migrated tables,
column/primary-key coverage, large payload round-trips, generated fields,
composite IDs and sealed-snapshot rejection. Server-database execution remains
deferred.

`RepositoryPatientVisitScenarioTest` replicates the chronic-care, routine-check
and pregnancy visits using only entities and repository methods for fixture
writes and clinical reads. Each case seeds all three patients, excludes corrected
historical snapshots, checks measurements/diagnoses, compares writer visibility
with an independent transaction, commits, then restarts the application against
the same H2 file and confirms patient isolation. Additional cases cover
incomplete/deleted heads and composite repository IDs. These tests run
automatically under the existing Windows/Linux H2 `mvn verify` CI jobs; no
profile, Docker service or server-database configuration is required.

## Transactional visit services

Inject `VisitService` and `VisitHistoryService` into a Spring-managed caller.
Prepare a `VisitCommand` with an existing EHR/template, visit time, language,
territory, composer JSON, location, a nonempty measurement list and one coded
assessment with a narrative note. Measurements identify their registered
OBSERVATION archetype, element node, label, exact magnitude, units and event
time; assessments identify their EVALUATION archetype and diagnosis/note nodes.
The patient subject comes from the EHR status, not caller-supplied patient JSON.
EHR/metadata provisioning continues to use the repositories.

```java
VisitVersion saved = visitService.create(command);
VisitVersion corrected = visitService.correct(
        saved.versionedObjectId(), saved.versionUid(), replacementCommand);
var page = visitHistoryService.history(command.ehrId(), since, through, 0, 20);
VisitVersion deleted = visitService.delete(
        command.ehrId(), corrected.versionedObjectId(), corrected.versionUid(), committerJson);
```

Each write assigns storage IDs and flushes dependencies in order, then writes
the contribution and VERSION last to seal the immutable graph. A service call
commits atomically when it owns the transaction, or joins the caller's Spring
transaction. Corrections are **complete replacement snapshots**, not entity
updates or patches. Patient-scoped object/head locks serialize cooperating
writers; a changed expected head or a deletion tombstone raises
`StaleVersionException`. Tombstones return a null composition ID and leave
historical snapshots available for audit. Database guards remain the backstop
for direct writers; database/lock failures propagate rather than being hidden.

The writer checks metadata existence/RM types, the EHR's modifiable flag,
required values, JSON object syntax and exact `NUMERIC(38,12)` representability.
Clinical times must be complete `Instant` values with at most microsecond
precision and years 0001-9999; values are not silently rounded. It builds a
deliberately narrow workflow shape: event COMPOSITION, point-observation
histories, and one coded diagnosis plus text note. It is not a general
archetype-driven graph builder or clinical decision engine.

`VisitHistoryService.history` returns a `Slice<VisitSummary>` without a count
query, using an inclusive visit-start UTC interval, zero-based pages and sizes
1-100. Ordering is stable by start time/composition ID. `chart` accepts the
same bounds plus a `ChartQuery`, and reads typed measurements/assessments from
**only that page's immutable snapshot IDs**, in one read-only transaction.
Measurements also respect the upper event-time cutoff. Only current complete
heads appear; this is not historical "as-of commit time" reconstruction.
The queryable flag is enforced. Separate page requests are not a frozen
multi-request snapshot, and page size bounds visits, not all descendant rows.
Services enforce EHR ownership, **not caller authorization or consent**; a
hosting application must authorize access before invoking them.

`TemplateValidationService.validate(templateKey, canonicalPayload)` validates
complete canonical RM JSON against an existing **OPT2_JSON** definition using
Archie 4.1.0, including RM invariants and archetype constraints. Invalid JSON,
wrong roots, unsupported formats and constraint violations raise
`VisitValidationException`; there is no permissive fallback or remote download.
Archie is now packaged as a production dependency. Compilation/registration
of ADL into trusted, self-contained OPT2 remains outside the service.

Measurements/assessments can optionally carry a `VisitCommand.TemplatePayload`.
The writer validates it before writing, checks its archetype and exposed
language/encoding/subject/provider/value projections, and retains it on the
entry LOCATABLE. Observations must describe one matching point event and
history origin; ambiguous element nodes are rejected. Without that optional
payload, only workflow/relational validation applies. A composition template
reference alone does **not** make the generated graph template-conformant:
full COMPOSITION conformance and unprojected subtree/node agreement remain
outside this narrow builder. Direct repository/SQL writes bypass these
application checks, though database integrity guards still apply.

## Implemented phases

The master changelog explicitly includes 39 XML files in dependency order.
The five model phases and subsequent integrity/query hardening run by default;
they are implementation boundaries, not runtime feature flags. Portable
Liquibase XML defines tables, foreign keys, unique
constraints and indexes. Small standard SQL CHECK constraints cover invariants
not available in Liquibase Community's XML change types.
Ownership, snapshot sealing and UTC maintenance use Java Liquibase changes
and row triggers: Java for embedded H2, generated SQL for PostgreSQL/MySQL.
Keep this application's migration classes on the classpath of H2 writers.
The migration account also needs trigger/function creation privileges.

| Priority / phase | Files | Relational models |
| --- | --- | --- |
| 1. Core clinical record | `000`-`006` | Archetype definitions, versioned template metadata, EHR, LOCATABLE, EHR_STATUS, COMPOSITION, EVENT_CONTEXT |
| 2. Clinical content and values | `007`-`016` | SECTION; OBSERVATION, EVALUATION, INSTRUCTION, ACTION, ADMIN_ENTRY and integration GENERIC_ENTRY in a shared content table; HISTORY; POINT_EVENT / INTERVAL_EVENT; ITEM_TREE / ITEM_LIST / ITEM_TABLE / ITEM_SINGLE; CLUSTER; DATA_VALUE; ELEMENT; ACTIVITY; PARTICIPATION |
| 3. Change control and navigation | `017`-`022` | CONTRIBUTION with audit, VERSIONED_OBJECT, ORIGINAL_VERSION / IMPORTED_VERSION, ATTESTATION, FOLDER and ordered item references, LINK |
| 4. Demographics | `023`-`028` | PERSON / ORGANISATION / GROUP / AGENT / ROLE in PARTY, PARTY_IDENTITY, CONTACT, ADDRESS, PARTY_RELATIONSHIP, CAPABILITY |
| 5. Exchange | `029`-`031` | EXTRACT, EXTRACT_CHAPTER / EXTRACT_ENTITY_CHAPTER, typed extract content including X_VERSIONED_OBJECT payloads |
| 6. Integrity and visit queries | `032`-`034` | Containment positions, selected cross-row EHR/type/owner constraints, patient/archetype/category and parent/node indexes |
| 7. Ownership and linear history | `035`-`036` | Maintained containment roots, fixed subtype/owner guards, immutable snapshots, concurrent successor protection, deletion tombstones and current-version views |
| 8. Chronological projections | `037` | Maintained UTC timestamps and explicit precision/status fields for context, history, event, action and DV_DATE_TIME values; query indexes |
| 9. Care-order workflows | `038` | Same-patient ACTION/INSTRUCTION/ACTIVITY links and a version-aware order-status view |

Original ADL 2 observation/evaluation fixtures and generated OPT2 templates
are validated with [Archie 4.1.0](https://github.com/openEHR/archie)
(Apache-2.0). They are not copied CKM artifacts or clinical recommendations.

See the [RM coverage inventory](docs/rm-coverage.md) for the implemented
**relational / payload-only / derived / unsupported** mapping, integrity limits
and upgrade guidance. The [patient-visit query guide](docs/patient-visit-queries.md)
shows supported access patterns and their indexes.

All application tables use the `oe_` prefix. Liquibase additionally maintains
`DATABASECHANGELOG` and `DATABASECHANGELOGLOCK`. Every changeset has an explicit
reverse-order rollback. Rollbacks **delete data** and are intended only for
controlled recovery or disposable tests, not automatic production downgrade.
DDL is not fully transactional on MySQL; back up before upgrading and investigate
partial failures before retrying.

## Mapping contract and boundaries

This is a **hybrid relational storage foundation**, not a complete openEHR server
or a fully normalized implementation of every RM attribute. It targets the
[openEHR Reference Model 1.1.0](https://specifications.openehr.org/releases/RM/Release-1.1.0/).
The [CKM](https://ckm.openehr.org/ckm/) catalogue supplies evolving archetypes and
templates, not a finite list of RM tables. No CKM content is downloaded or copied.
Store the selected ADL definitions and OPT definitions in the metadata tables;
multiple archetypes share these generic clinical tables.

* **Identity:** `id`, `ehr_id`, and `template_key` are application-assigned storage
  keys (normally UUID strings, maximum 36 characters). `uid_value` and
  `version_uid` retain RM identifiers separately. Historical snapshots have
  distinct storage keys even when an RM identifier is repeated.
* **Containment:** create an `oe_locatable` row and the corresponding subtype row
  with the same `id`. Its `parent_id`, RM `attribute_name`, and zero-based
  `ordinal` retain nested structure and ordering. `archetype_node_id`,
  `archetype_path`, `name_value`, and optional coded `name_payload` preserve
  archetype addressing. A structure such as observation `data` is a HISTORY
  child; event `data` is an ITEM_STRUCTURE child; ELEMENT/CLUSTER items are
  children of their containing structure. Observation `state`, history
  `summary`, entry `protocol`, activity `description`, party `details`, and
  relationship `details` use the same containment mechanism.
  GENERIC_ENTRY inherits CONTENT_ITEM, not ENTRY: its row in the shared
  `oe_entry` table does not require ENTRY's language, encoding or subject.
  `root_id` is database-maintained; omit it on INSERT. EHR ownership and RM
  type cannot change. Only unsealed leaf nodes can be reparented.
* **Serialization:** payload columns contain complete openEHR canonical JSON
  objects, except metadata definitions (`ADL`, `OPT_XML`, etc.) whose format is
  explicit. CLOBs map to each database's large-text type, not a small VARCHAR.
  `oe_locatable.rm_payload` can retain a complete subtree, including uncommon
  types such as EHR_ACCESS and any attributes without dedicated columns.
  Feeders, party proxies/references, audits, transitions, intervals, signatures,
  merge ancestry and extract folder trees are retained in their enclosing
  payloads rather than normalized into separate tables. Populating these
  payloads is the writer's responsibility; the migrator does not serialize or
  validate them.
* **Values:** `oe_data_value.canonical_payload` is required and authoritative.
  It can represent every RM DATA_VALUE family: text/coded text, boolean,
  identifier, quantity/count/proportion, ordinal/scale, date/time/date-time/
  duration, interval, state, URI/EHR URI, parsable data and multimedia (binary
  content is base64 in canonical JSON). Optional columns are query projections,
  not replacements for the full value, precision, terminology, mappings,
  accuracy or reference ranges. `decimal(38,12)` projections cannot express all
  RM real numbers; keep the exact original in the payload. The writer must keep
  projections and payloads consistent in one transaction.
* **Time:** lexical ISO 8601 values/payloads retain original offsets and precision.
  Triggers maintain timezone-naive UTC `datetime(6)` projections for supported,
  complete offset-bearing date-times. Partial, unzoned, sub-microsecond and
  unsupported-format values have null UTC projections and explicit statuses;
  no timezone or precision is invented. Bind UTC `LocalDateTime` parameters,
  not session-local timestamps. See the query guide for the exact policy.
* **History:** a VERSIONED_OBJECT groups immutable version snapshots. Each
  version links its contribution, commit audit and local root `data_id`.
  The full original/imported version is retained in `canonical_payload`,
  including imported original version data. Local histories must be complete,
  linear `objectUID::creatingSystem::revision` chains starting at 1.
  Insert the version **last**, after the entire graph, in the same transaction:
  it seals the graph immediately. Corrections use new snapshots and the current
  predecessor UID; stale competing successors are rejected. Lifecycle `523`
  requires a data-free tombstone; `532`/`553` require data. Deleted objects cannot
  be restored. `oe_version_head` includes deleted/incomplete heads;
  `oe_current_version` and `oe_current_composition` expose only complete live
  heads, never falling back to an older complete version. Branches, merges and
  incomplete imported predecessor chains are unsupported.
* **References:** external party references, folder items, links and extract
  entities need not resolve locally. Demographic `target_party_id` and extract
  `versioned_object_id` are optional local joins alongside the canonical
  reference/payload. A clinical PARTY_SELF proxy is not a demographic PARTY row.

The database enforces referential integrity, identifier uniqueness, nonnegative
positions, subtype discriminators for closed unions, interval-event required
fields, instruction/action required fields, participation ownership, and an
ELEMENT's exclusive choice of value or null flavour. New migrations also reject
direct self-parenting, blank child attributes, duplicate sibling positions,
EHR/type/owner mismatches, including null-EHR containment bypasses. Entry/section
owners must be their actual containment root. Version data, contribution and
versioned object must share EHR ownership. Committed graphs, referenced versioned
object/contribution metadata, versions and existing attestations are immutable;
new attestations remain allowed. Deletes do not cascade.
It does **not** enforce JSON/ADL syntax, archetype/template conformance,
terminology validity, every RM parent/attribute combination, mandatory subtype
rows/child structures/cardinalities, transition legality, or agreement between
canonical payloads and writer-supplied projections. Writers must validate these rules with an openEHR RM/archetype
validator and commit a complete graph atomically. ACL/consent enforcement, AQL,
REST APIs, CKM synchronization and clinical terminology services are out of
scope. Do not treat successful migrations alone as openEHR conformance.

On existing databases, `032`-`038` validate/backfill stored data without changing the
original changesets. Fix incompatible ownership/types or sibling ordinals
and incomplete/branched version histories before upgrading; migrations do not
silently repair them. Stop writers during migration, especially while triggers
are replaced. H2/MySQL DDL is not fully transactional: back up and inspect any
partial failure before retrying. Writers must supply
distinct ordinals within each parent/attribute collection. See the coverage
inventory for SQL null semantics and the new constraints' exact scope.

## Verification

`mvn verify` uses a fresh temporary **H2 file** database (not H2 compatibility
mode), starts the real Spring Boot runner, writes a clinical record and
demographic/extract/version data, closes and reopens the database, checks
idempotency and constraints, rolls all migrations back, then reapplies them.
It also round-trips an archetype definition larger than 64 KiB.
Additional cases exercise visit queries, the new integrity rules and upgrading
a populated original 32-change schema, rolling back the seven appended
migrations, then reapplying them without losing the original data.

`PatientVisitScenarioTest` exercises chronic care, routine checkup and pregnancy
follow-up on independently migrated H2 file databases. Each scenario reviews
prior diagnoses and measurement trends, records new OBSERVATIONs and a
clinician-entered EVALUATION/diagnosis, and reads the committed chart back.
Multiple-patient fixtures check isolation, event-time cutoffs, exclusion of
superseded snapshots and visibility across concurrent sessions. See
[executable visit scenarios](docs/patient-visit-queries.md#executable-visit-scenarios)
for the fixtures and limits of these guarantees.
Additional scenarios cover ownership rejection, immutable corrections,
measurement removal, tombstones, two competing writers, mixed-offset UTC
ordering, and medication/laboratory action completion/cancellation and rollback.
`ArchetypeFixtureTest` compiles the original ADL fixtures, generates OPT2 and RM
instances, rejects constraint violations, and validates persisted payloads after
reopening H2. `VisitServiceScenarioTest` reuses all three patient fixtures
through the services, verifies restart persistence, patient isolation,
current-head correction/deletion, concurrent stale-edit rejection, rollback
after a late VERSION failure, outer-transaction rollback/reader isolation,
bounded pages and event cutoffs, EHR flags, and production OPT2 validation.
These tests run automatically in the same H2 CI jobs.

Push/PR CI runs H2 file databases on Windows and Linux. PostgreSQL/MySQL jobs
are deferred by default; they can be explicitly enabled through the workflow's
manual `test_server_databases` input. Those server databases remain unverified
in this implementation session. To opt into a real-server run yourself:

```powershell
$env:TEST_DB_URL = "jdbc:postgresql://localhost:5432/openehr_test"
$env:TEST_DB_USERNAME = "openehr"
$env:TEST_DB_PASSWORD = "<test-password>"
mvn --batch-mode --no-transfer-progress verify
```

**Use an empty, dedicated disposable database. The test deliberately inserts
fixtures and rolls back every application table, deleting all of its data.**
`TEST_DB_*` variables are test-only and distinct from the runner's `DB_*`
settings to avoid accidentally testing against the application's database.
