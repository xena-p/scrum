package edu.tmu.group67.scrum_development.sprint.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import edu.tmu.group67.scrum_development.enums.Level;
import edu.tmu.group67.scrum_development.enums.Status;
import edu.tmu.group67.scrum_development.productbacklog.model.entity.BacklogItemEntity;
import edu.tmu.group67.scrum_development.productbacklog.repository.BacklogItemRepository;
import edu.tmu.group67.scrum_development.sprint.model.entity.SprintEntity;
import edu.tmu.group67.scrum_development.sprint.repository.SprintRepository;
import edu.tmu.group67.scrum_development.sprintbacklog.model.entity.SprintBacklogItemEntity;
import edu.tmu.group67.scrum_development.sprintbacklog.repository.SprintBacklogItemRepository;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SprintService {
    private final SprintRepository sprintRepository;
    private final BacklogItemRepository backlogItemRepository;
    private final SprintBacklogItemRepository sprintBacklogRepository;

    // Creates a new sprint proposal with PLANNED status
    public SprintEntity createSprint(@NonNull String name, LocalDateTime startDate, LocalDateTime endDate, int capacity) {
        List<SprintEntity> activeSprints = sprintRepository.findByStatus(Status.ACTIVE);
        if (!activeSprints.isEmpty()) {
            throw new RuntimeException("A sprint is already active. Complete it before starting a new one.");
        }

        SprintEntity newSprint = SprintEntity.builder()
                .name(name)
                .startDate(startDate)
                .endDate(endDate)
                .status(Status.PLANNED)
                .capacity(capacity)
                .isApproved(false)
                .build();
        return sprintRepository.save(newSprint);
    }

    // Auto-selects highest-priority PLANNED items that fit within the sprint's capacity
    @Transactional
    public List<SprintBacklogItemEntity> generateSprintProposal(Long sprintId) {
        SprintEntity sprint = sprintRepository.findById(sprintId)
                .orElseThrow(() -> new RuntimeException("Sprint not found"));

        if (sprint.isApproved()) {
            throw new RuntimeException("Cannot regenerate proposal for an approved sprint");
        }

        // Clear any previously generated items for this sprint
        List<SprintBacklogItemEntity> existing = sprintBacklogRepository.findBySprintId_Id(sprintId);
        sprintBacklogRepository.deleteAll(existing);

        // Fetch PLANNED items sorted by priority HIGH → MEDIUM → LOW
        List<BacklogItemEntity> plannedItems = backlogItemRepository.findByStatus(Status.PLANNED)
                .stream()
                .filter(item -> !isCommittedOrDone(item.getId()))
                .sorted(Comparator.comparingInt(item -> priorityOrder(item.getPriority())))
                .toList();

        List<SprintBacklogItemEntity> proposalItems = new ArrayList<>();
        int remainingCapacity = sprint.getCapacity();

        for (BacklogItemEntity item : plannedItems) {
            if (item.getEffort() <= remainingCapacity) {
                proposalItems.add(SprintBacklogItemEntity.builder()
                        .sprintId(sprint)
                        .backlogItemId(item)
                        .plannedEffort(item.getEffort())
                        .actualEffort(0)
                        .locked(false)
                        .status(Status.PLANNED)
                        .build());
                remainingCapacity -= item.getEffort();
            }
        }

        return sprintBacklogRepository.saveAll(proposalItems);
    }

    // Customer rep approves or rejects a sprint proposal
    @Transactional
    public SprintEntity processSprintProposal(Long sprintId, boolean approved) {
        SprintEntity sprint = sprintRepository.findById(sprintId)
                .orElseThrow(() -> new RuntimeException("Sprint not found"));

        if (sprint.isApproved() || sprint.getStatus() != Status.PLANNED) {
            throw new RuntimeException("Only a pending proposal can be approved or rejected");
        }

        if (approved) {
            if (!sprintRepository.findByStatus(Status.ACTIVE).isEmpty()) {
                throw new RuntimeException("A sprint is already active. Complete it before approving another.");
            }

            // Items may have changed since the proposal was built, so check again before committing
            List<SprintBacklogItemEntity> items = sprintBacklogRepository.findBySprintId_Id(sprintId);
            int totalEffort = 0;
            for (SprintBacklogItemEntity item : items) {
                BacklogItemEntity backlogItem = item.getBacklogItemId();
                if (backlogItem.getStatus() != Status.PLANNED || isCommittedOrDone(backlogItem.getId())) {
                    throw new RuntimeException("\"" + backlogItem.getTitle() + "\" is no longer available");
                }
                totalEffort += backlogItem.getEffort();
            }
            if (totalEffort > sprint.getCapacity()) {
                throw new RuntimeException("Proposal needs " + totalEffort + " hrs but the sprint capacity is "
                        + sprint.getCapacity() + " hrs");
            }

            sprint.setApproved(true);
            sprint.setStatus(Status.ACTIVE);
            sprint.setStartDate(LocalDateTime.now());
            sprintRepository.save(sprint);

            // Lock all sprint backlog items and set them to IN_PROGRESS
            for (SprintBacklogItemEntity item : items) {
                item.setPlannedEffort(item.getBacklogItemId().getEffort());
                item.setLocked(true);
                item.setStatus(Status.IN_PROGRESS);
                item.getBacklogItemId().setStatus(Status.IN_PROGRESS);
            }
            sprintBacklogRepository.saveAll(items);
        } else {
            // Rejected — delete sprint backlog items then the sprint
            List<SprintBacklogItemEntity> items = sprintBacklogRepository.findBySprintId_Id(sprintId);
            sprintBacklogRepository.deleteAll(items);
            sprintRepository.delete(sprint);
            return null;
        }

        return sprint;
    }

    // Marks a sprint as complete
    @Transactional
    public SprintEntity completeSprint(@NonNull Long id) {
        SprintEntity sprint = sprintRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Sprint not found"));
        if (sprint.getStatus() != Status.ACTIVE) {
            throw new RuntimeException("Only an active sprint can be completed");
        }

        // Unfinished items go back to the product backlog
        for (SprintBacklogItemEntity item : sprintBacklogRepository.findBySprintId_Id(id)) {
            if (item.getStatus() != Status.DONE) {
                item.getBacklogItemId().setStatus(Status.PLANNED);
            }
        }

        sprint.setEndDate(LocalDateTime.now());
        sprint.setStatus(Status.DONE);
        return sprintRepository.save(sprint);
    }

    public List<SprintEntity> getSprints(Status status) {
        return sprintRepository.findByStatus(status);
    }

    public List<SprintEntity> getAllSprints() {
        return sprintRepository.findAll();
    }

    // True if the item was already finished, or is committed to the sprint that is running now
    private boolean isCommittedOrDone(Long backlogItemId) {
        return sprintBacklogRepository.findByBacklogItemId_Id(backlogItemId).stream()
                .anyMatch(i -> i.getSprintId().isApproved()
                        && (i.getStatus() == Status.DONE || i.getSprintId().getStatus() == Status.ACTIVE));
    }

    private int priorityOrder(Level priority) {
        if (priority == null) return 99;
        return switch (priority) {
            case HIGH -> 0;
            case MEDIUM -> 1;
            case LOW -> 2;
        };
    }
}
