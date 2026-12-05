package org.narxoz.config;

import org.junit.jupiter.api.Test;
import org.narxoz.domain.BudgetCheck;
import org.narxoz.domain.BusinessKey;
import org.narxoz.domain.DownstreamRejected;
import org.narxoz.domain.DownstreamUnavailable;
import org.narxoz.domain.PurchaseRequest;
import org.narxoz.domain.RequestId;
import org.narxoz.domain.RequestStatus;
import org.narxoz.domain.TransitionForbidden;
import org.narxoz.persistence.RequestJpa;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * The outbound port is a Mockito mock. No real HTTP, no database.
 * Lab 6 locks the README column "required call": the budget is checked BEFORE the status changes.
 */
class RequestServiceTest {

    /** An in-memory table: one row per id. Subclass, not a Mockito class mock (breaks on Java 26). */
    static class FakeTable extends RequestJpa {
        final Map<UUID, PurchaseRequest> rows = new HashMap<>();

        FakeTable() {
            super(null);
        }

        @Override
        public Optional<PurchaseRequest> findById(UUID id) {
            return Optional.ofNullable(rows.get(id));
        }

        @Override
        public void updateStatus(UUID id, RequestStatus status) {
            PurchaseRequest r = rows.get(id);
            rows.put(id, new PurchaseRequest(r.id(), r.businessKey(), status, r.title()));
        }

        RequestStatus status(RequestId id) {
            return rows.get(id.uuid()).status();
        }
    }

    private final BudgetCheck budget = mock(BudgetCheck.class);
    private final FakeTable table = new FakeTable();
    private final RequestService service = new RequestService(new AppConfig().rules(), table, budget);

    private RequestId draft(String key) {
        RequestId id = RequestId.newId();
        table.rows.put(id.uuid(), new PurchaseRequest(id, new BusinessKey(key), RequestStatus.DRAFT, "Laptops"));
        return id;
    }

    @Test
    void allowedDryRunMoveDoesNotCallTheBudget() {
        RequestId id = RequestId.newId();

        assertEquals(RequestStatus.APPROVED,
                service.processMove(id, RequestStatus.DRAFT, RequestStatus.APPROVED));

        verifyNoInteractions(budget);
    }

    @Test
    void forbiddenMoveDoesNotCallTheBudget() {
        RequestId id = RequestId.newId();

        assertThrows(IllegalStateException.class,
                () -> service.processMove(id, RequestStatus.DRAFT, RequestStatus.ORDERED));

        verifyNoInteractions(budget);
    }

    @Test
    void budgetYesApprovesWithOneCall() {
        RequestId id = draft("PR-40");

        assertEquals(RequestStatus.APPROVED, service.approve(id, "daniyar").status());

        assertEquals(RequestStatus.APPROVED, table.status(id));
        verify(budget, times(1)).reserve(id, new BusinessKey("PR-40"));
    }

    @Test
    void budgetUnavailableKeepsTheRowDraft() {
        RequestId id = draft("PR-41");
        doThrow(new DownstreamUnavailable("downstream 503")).when(budget).reserve(any(), any());

        assertThrows(DownstreamUnavailable.class, () -> service.approve(id, "daniyar"));

        assertEquals(RequestStatus.DRAFT, table.status(id)); // timeout does NOT approve
        verify(budget, times(1)).reserve(any(), any());      // and it is not retried
    }

    @Test
    void budgetRejectedKeepsTheRowDraft() {
        RequestId id = draft("PR-42");
        doThrow(new DownstreamRejected("downstream 400")).when(budget).reserve(any(), any());

        assertThrows(DownstreamRejected.class, () -> service.approve(id, "daniyar"));

        assertEquals(RequestStatus.DRAFT, table.status(id));
        verify(budget, times(1)).reserve(any(), any());
    }

    @Test
    void secondApproveDoesNotCallTheBudgetAgain() {
        RequestId id = draft("PR-43");

        service.approve(id, "daniyar");
        PurchaseRequest again = service.approve(id, "daniyar");

        assertEquals(RequestStatus.APPROVED, again.status());
        verify(budget, times(1)).reserve(any(), any()); // the budget is never reserved twice
    }

    @Test
    void forbiddenTransitionDoesNotCallTheBudget() {
        RequestId id = RequestId.newId();
        table.rows.put(id.uuid(), new PurchaseRequest(id, new BusinessKey("PR-44"), RequestStatus.REJECTED, "Laptops"));

        assertThrows(TransitionForbidden.class, () -> service.approve(id, "daniyar"));

        verifyNoInteractions(budget);
        assertEquals(RequestStatus.REJECTED, table.status(id));
    }
}
