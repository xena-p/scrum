package edu.tmu.group67.scrum_development.analytics.service;

import edu.tmu.group67.scrum_development.analytics.model.dto.ReportDto;
import edu.tmu.group67.scrum_development.enums.Status;
import edu.tmu.group67.scrum_development.sprint.model.entity.SprintEntity;
import edu.tmu.group67.scrum_development.sprint.repository.SprintRepository;
import edu.tmu.group67.scrum_development.sprintbacklog.model.entity.SprintBacklogItemEntity;
import edu.tmu.group67.scrum_development.sprintbacklog.repository.SprintBacklogItemRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ReportService {

    private final SprintRepository sprintRepository;
    private final SprintBacklogItemRepository sprintBacklogItemRepository;

    public ReportDto generateReport(Long sprintId) {
        SprintEntity sprint = sprintRepository.findById(sprintId)
                .orElseThrow(() -> new RuntimeException("Sprint not found"));

        List<SprintBacklogItemEntity> items = sprintBacklogItemRepository.findBySprintId_Id(sprintId);

        int totalItems = items.size();
        int completedItems = (int) items.stream().filter(i -> i.getStatus() == Status.DONE).count();
        int totalPlannedEffort = items.stream().mapToInt(SprintBacklogItemEntity::getPlannedEffort).sum();
        int totalActualEffort = items.stream().mapToInt(SprintBacklogItemEntity::getActualEffort).sum();

        // Ideal: linear from the planned effort down to 0 over 10 days.
        // Actual: planned effort still open at the end of each day since approval.
        LocalDate start = sprint.isApproved() && sprint.getStartDate() != null
                ? sprint.getStartDate().toLocalDate() : null;
        LocalDate lastDay = sprint.getStatus() == Status.DONE && sprint.getEndDate() != null
                ? sprint.getEndDate().toLocalDate() : LocalDate.now();

        List<Map<String, Object>> burndownData = new ArrayList<>();
        for (int day = 0; day <= 10; day++) {
            Map<String, Object> point = new HashMap<>();
            point.put("day", day);
            point.put("ideal", totalPlannedEffort - (totalPlannedEffort * day / 10));
            if (day == 0) {
                point.put("actual", totalPlannedEffort);
            } else if (start != null && !start.plusDays(day - 1).isAfter(lastDay)) {
                // Day 1 is the approval date
                LocalDate date = start.plusDays(day - 1);
                int burned = items.stream()
                        .filter(i -> i.getCompletedAt() != null
                                && !i.getCompletedAt().toLocalDate().isAfter(date))
                        .mapToInt(SprintBacklogItemEntity::getPlannedEffort)
                        .sum();
                point.put("actual", totalPlannedEffort - burned);
            }
            burndownData.add(point);
        }
        int remainingEffort = totalPlannedEffort - items.stream()
                .filter(i -> i.getStatus() == Status.DONE)
                .mapToInt(SprintBacklogItemEntity::getPlannedEffort)
                .sum();

        return ReportDto.builder()
                .sprintId(sprint.getId())
                .sprintName(sprint.getName())
                .totalItems(totalItems)
                .completedItems(completedItems)
                .totalPlannedEffort(totalPlannedEffort)
                .totalActualEffort(totalActualEffort)
                .remainingEffort(remainingEffort)
                .burndownData(burndownData)
                .build();
    }

    public List<ReportDto> getAllReports() {
        return sprintRepository.findAll().stream()
                .map(s -> generateReport(s.getId()))
                .collect(Collectors.toList());
    }
}
