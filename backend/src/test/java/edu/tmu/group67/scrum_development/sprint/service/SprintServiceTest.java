package edu.tmu.group67.scrum_development.sprint.service;

import edu.tmu.group67.scrum_development.enums.Level;
import edu.tmu.group67.scrum_development.enums.Status;
import edu.tmu.group67.scrum_development.productbacklog.model.entity.BacklogItemEntity;
import edu.tmu.group67.scrum_development.productbacklog.repository.BacklogItemRepository;
import edu.tmu.group67.scrum_development.sprint.model.entity.SprintEntity;
import edu.tmu.group67.scrum_development.sprint.repository.SprintRepository;
import edu.tmu.group67.scrum_development.sprintbacklog.model.entity.SprintBacklogItemEntity;
import edu.tmu.group67.scrum_development.sprintbacklog.repository.SprintBacklogItemRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SprintServiceTest {

    @Mock SprintRepository sprints;
    @Mock BacklogItemRepository backlog;
    @Mock SprintBacklogItemRepository sprintBacklog;
    @InjectMocks SprintService service;

    private BacklogItemEntity item(long id, int effort, Level priority) {
        return BacklogItemEntity.builder()
                .id(id).title("item " + id).effort(effort).priority(priority).status(Status.PLANNED).build();
    }

    private SprintEntity proposal(int capacity) {
        SprintEntity sprint = SprintEntity.builder().id(1L).capacity(capacity).status(Status.PLANNED).build();
        when(sprints.findById(1L)).thenReturn(Optional.of(sprint));
        return sprint;
    }

    private SprintBacklogItemEntity entry(SprintEntity sprint, BacklogItemEntity item, Status status) {
        return SprintBacklogItemEntity.builder()
                .sprintId(sprint).backlogItemId(item).plannedEffort(item.getEffort()).status(status).build();
    }

    private List<Long> generate(BacklogItemEntity... items) {
        when(backlog.findByStatus(Status.PLANNED)).thenReturn(List.of(items));
        when(sprintBacklog.saveAll(any())).thenAnswer(call -> call.getArgument(0));
        return service.generateSprintProposal(1L).stream().map(i -> i.getBacklogItemId().getId()).toList();
    }

    @Test
    void proposalPicksHigherPriorityFirst() {
        proposal(20);
        assertEquals(List.of(3L, 2L, 1L),
                generate(item(1, 2, Level.LOW), item(2, 2, Level.MEDIUM), item(3, 2, Level.HIGH)));
    }

    @Test
    void proposalSkipsItemsThatDoNotFitAndKeepsFilling() {
        proposal(10);
        assertEquals(List.of(1L, 3L),
                generate(item(1, 6, Level.HIGH), item(2, 8, Level.MEDIUM), item(3, 4, Level.LOW)));
    }

    @Test
    void proposalLeavesOutFinishedItems() {
        proposal(10);
        SprintEntity old = SprintEntity.builder().status(Status.DONE).isApproved(true).build();
        BacklogItemEntity finished = item(1, 2, Level.HIGH);
        when(sprintBacklog.findByBacklogItemId_Id(anyLong())).thenReturn(List.of());
        when(sprintBacklog.findByBacklogItemId_Id(1L)).thenReturn(List.of(entry(old, finished, Status.DONE)));

        assertEquals(List.of(2L), generate(finished, item(2, 2, Level.LOW)));
    }

    @Test
    void approvalLocksItemsAndStartsSprint() {
        SprintEntity sprint = proposal(10);
        SprintBacklogItemEntity entry = entry(sprint, item(1, 6, Level.HIGH), Status.PLANNED);
        when(sprintBacklog.findBySprintId_Id(1L)).thenReturn(List.of(entry));

        service.processSprintProposal(1L, true);

        assertEquals(Status.ACTIVE, sprint.getStatus());
        assertNotNull(sprint.getStartDate());
        assertTrue(entry.isLocked());
        assertEquals(Status.IN_PROGRESS, entry.getBacklogItemId().getStatus());
    }

    @Test
    void approvalRefusesProposalOverCapacity() {
        SprintEntity sprint = proposal(10);
        when(sprintBacklog.findBySprintId_Id(1L))
                .thenReturn(List.of(entry(sprint, item(1, 11, Level.HIGH), Status.PLANNED)));

        assertThrows(RuntimeException.class, () -> service.processSprintProposal(1L, true));
        assertFalse(sprint.isApproved());
    }

    @Test
    void approvedSprintCannotBeRejected() {
        SprintEntity sprint = proposal(10);
        sprint.setApproved(true);
        sprint.setStatus(Status.ACTIVE);

        assertThrows(RuntimeException.class, () -> service.processSprintProposal(1L, false));
        verify(sprints, never()).delete(any());
    }

    @Test
    void completingReturnsUnfinishedItemsToBacklog() {
        SprintEntity sprint = proposal(10);
        sprint.setStatus(Status.ACTIVE);
        SprintBacklogItemEntity open = entry(sprint, item(1, 2, Level.HIGH), Status.IN_PROGRESS);
        open.getBacklogItemId().setStatus(Status.IN_PROGRESS);
        SprintBacklogItemEntity done = entry(sprint, item(2, 2, Level.LOW), Status.DONE);
        done.getBacklogItemId().setStatus(Status.DONE);
        when(sprintBacklog.findBySprintId_Id(1L)).thenReturn(List.of(open, done));

        service.completeSprint(1L);

        assertEquals(Status.PLANNED, open.getBacklogItemId().getStatus());
        assertEquals(Status.DONE, done.getBacklogItemId().getStatus());
        assertEquals(Status.DONE, sprint.getStatus());
    }

}
