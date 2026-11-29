package net.talaatharb.openehr.service;

import java.time.Instant;
import java.util.List;

import lombok.RequiredArgsConstructor;
import net.talaatharb.openehr.repository.CompositionRepository;
import net.talaatharb.openehr.repository.DataValueRepository;
import net.talaatharb.openehr.repository.EhrStatusRepository;
import net.talaatharb.openehr.repository.EntryRepository;
import net.talaatharb.openehr.repository.projection.AssessmentResult;
import net.talaatharb.openehr.repository.projection.MeasurementResult;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class VisitHistoryService {

    private final CompositionRepository compositions;
    private final EhrStatusRepository statuses;
    private final DataValueRepository values;
    private final EntryRepository entries;

    public Slice<VisitSummary> history(String ehrId, Instant since, Instant through, int page, int size) {
        VisitChecks.text(ehrId, "EHR ID", 36);
        var start = VisitChecks.utc(since);
        var end = VisitChecks.utc(through);
        if (start.isAfter(end) || page < 0 || size < 1 || size > 100) {
            throw new VisitValidationException("History requires an ordered UTC interval, page >= 0 and size between 1 and 100");
        }
        var status = statuses.findByEhrId(ehrId)
                .orElseThrow(() -> new VisitValidationException("Unknown EHR or missing EHR status"));
        if (!Boolean.TRUE.equals(status.getIsQueryable())) {
            throw new VisitValidationException("EHR is not queryable");
        }
        return compositions.findCurrentInPeriod(ehrId, start, end, PageRequest.of(page, size));
    }

    public Chart chart(String ehrId, Instant since, Instant through, int page, int size, ChartQuery query) {
        if (query == null) {
            throw new VisitValidationException("Chart query is required");
        }
        VisitChecks.text(query.measurementArchetypeId(), "Measurement archetype", 255);
        VisitChecks.text(query.measurementNodeId(), "Measurement node", 255);
        VisitChecks.text(query.assessmentArchetypeId(), "Assessment archetype", 255);
        VisitChecks.text(query.terminologyId(), "Terminology", 255);
        VisitChecks.text(query.diagnosisNodeId(), "Diagnosis node", 255);
        VisitChecks.text(query.noteNodeId(), "Note node", 255);
        var visits = history(ehrId, since, through, page, size);
        var ids = visits.getContent().stream().map(VisitSummary::compositionId).toList();
        return new Chart(visits, values.findMeasurementsInCompositions(ehrId, ids,
                query.measurementArchetypeId(), query.measurementNodeId(), VisitChecks.utc(through)),
                entries.findAssessmentsInCompositions(ehrId, ids, query.assessmentArchetypeId(),
                        query.terminologyId(), query.diagnosisNodeId(), query.noteNodeId()));
    }

    public record ChartQuery(String measurementArchetypeId, String measurementNodeId, String assessmentArchetypeId,
            String terminologyId, String diagnosisNodeId, String noteNodeId) { }

    public record Chart(Slice<VisitSummary> visits, List<MeasurementResult> measurements, List<AssessmentResult> assessments) {
        public Chart {
            measurements = List.copyOf(measurements);
            assessments = List.copyOf(assessments);
        }
    }
}
