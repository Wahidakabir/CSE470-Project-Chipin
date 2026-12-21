package com.chipin.chipin;

import com.chipin.chipin.service.BillWorkspace;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

// Feature 2: which group and which members the bills page uses. No database needed.
class BillWorkspaceTest {

    private static final Function<String, List<String>> NO_GROUPS = key -> List.of();

    @Test
    void realGroupUsesItsOwnMembersAndKey() {
        Function<String, List<String>> groups = key -> List.of("Abcs", "Rimi");
        BillWorkspace ws = BillWorkspace.choose("grp_abcs_trip_1234", "Abcs", groups);
        assertEquals("grp_abcs_trip_1234", ws.groupId());
        assertEquals(List.of("Abcs", "Rimi"), ws.members());
    }

    @Test
    void defaultAccountsAlsoHaveAPrivatePersonalWorkspace() {
        BillWorkspace ws = BillWorkspace.choose("personal_mufliha", "Mufliha", NO_GROUPS);
        assertEquals("personal_mufliha", ws.groupId());
        assertEquals(List.of("Mufliha"), ws.members());
    }

    @Test
    void otherUserWorksAloneInTheirPersonalWorkspace() {
        BillWorkspace ws = BillWorkspace.choose("personal_abcs", "Abcs", NO_GROUPS);
        assertEquals("personal_abcs", ws.groupId());
        assertEquals(List.of("Abcs"), ws.members());
    }

    @Test
    void outsiderGetsNothingFromAGroup() {
        Function<String, List<String>> groups = key -> List.of("Rimi");
        BillWorkspace ws = BillWorkspace.choose("grp_rimi_trip_1", "Abcs", groups);
        assertEquals("none", ws.groupId());
        assertTrue(ws.members().isEmpty());
    }

    @Test
    void hasMemberIgnoresCaseAndSpaces() {
        BillWorkspace ws = new BillWorkspace("g", List.of("Abcs", "Rimi"));
        assertTrue(ws.hasMember(" rimi "));
        assertFalse(ws.hasMember("Mufliha"));
        assertFalse(ws.hasMember(null));
    }
}
