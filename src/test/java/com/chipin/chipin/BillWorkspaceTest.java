package com.chipin.chipin;

import com.chipin.chipin.service.BillWorkspace;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

// Feature 2: which group and which members the bills page uses. No database needed.
class BillWorkspaceTest {

    private static final List<String> DEMO = List.of("Afifa", "Mufliha", "Musarrat", "Sayma");
    private static final Function<String, List<String>> NO_GROUPS = key -> List.of();

    @Test
    void realGroupUsesItsOwnMembersAndKey() {
        Function<String, List<String>> groups = key -> List.of("Abcs", "Rimi");
        BillWorkspace ws = BillWorkspace.choose("grp_abcs_trip_1234", "Abcs", DEMO, groups);
        assertEquals("grp_abcs_trip_1234", ws.groupId());
        assertEquals(List.of("Abcs", "Rimi"), ws.members());
    }

    @Test
    void demoMemberInPersonalWorkspaceKeepsTheDemoGroup() {
        BillWorkspace ws = BillWorkspace.choose("personal_mufliha", "Mufliha", DEMO, NO_GROUPS);
        assertEquals(BillWorkspace.DEMO_GROUP_ID, ws.groupId());
        assertEquals(DEMO, ws.members());
    }

    @Test
    void demoNameMatchIgnoresCase() {
        BillWorkspace ws = BillWorkspace.choose("personal_mufliha", "mufliha", DEMO, NO_GROUPS);
        assertEquals(BillWorkspace.DEMO_GROUP_ID, ws.groupId());
    }

    @Test
    void otherUserWorksAloneInTheirPersonalWorkspace() {
        BillWorkspace ws = BillWorkspace.choose("personal_abcs", "Abcs", DEMO, NO_GROUPS);
        assertEquals("personal_abcs", ws.groupId());
        assertEquals(List.of("Abcs"), ws.members());
    }

    @Test
    void groupKeyWithNoMembersFallsBackToPersonal() {
        BillWorkspace ws = BillWorkspace.choose("grp_gone_1", "Abcs", DEMO, NO_GROUPS);
        assertEquals("grp_gone_1", ws.groupId());
        assertEquals(List.of("Abcs"), ws.members());
    }

    @Test
    void hasMemberIgnoresCaseAndSpaces() {
        BillWorkspace ws = new BillWorkspace("g", List.of("Abcs", "Rimi"));
        assertTrue(ws.hasMember(" rimi "));
        assertFalse(ws.hasMember("Mufliha"));
        assertFalse(ws.hasMember(null));
    }
}
