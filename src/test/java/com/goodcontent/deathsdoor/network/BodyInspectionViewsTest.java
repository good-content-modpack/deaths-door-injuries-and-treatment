package com.goodcontent.deathsdoor.network;

import org.junit.jupiter.api.Test;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class BodyInspectionViewsTest {
    @Test void removingSubjectClosesAllItsViewsAndDoesNotTouchOtherSubjects() {
        var views = new BodyInspectionViews();
        UUID left = UUID.randomUUID(), right = UUID.randomUUID(), first = UUID.randomUUID(), second = UUID.randomUUID();
        views.show(first, left);
        views.show(second, left);
        views.show(right, right);
        assertEquals(Set.of(first, second), Set.copyOf(views.removeSubject(left)));
        assertTrue(views.viewersOf(left).isEmpty());
        assertFalse(views.viewing(first, left));
        assertFalse(views.viewing(second, left));
        assertTrue(views.viewing(right, right));
        assertTrue(views.removeSubject(left).isEmpty());
        views.show(first, left);
        assertTrue(views.viewing(first, left), "Only an explicit re-open recreates a view");
    }

    @Test void anInvalidatedOldSubjectCannotCloseAReplacementView() {
        var views = new BodyInspectionViews();
        UUID viewer = UUID.randomUUID(), oldTarget = UUID.randomUUID(), newTarget = UUID.randomUUID();
        views.show(viewer, oldTarget);
        views.show(viewer, newTarget);
        assertFalse(views.close(viewer, oldTarget));
        assertTrue(views.removeSubject(oldTarget).isEmpty());
        assertTrue(views.viewing(viewer, newTarget));
        assertTrue(views.close(viewer, newTarget));
    }
}
