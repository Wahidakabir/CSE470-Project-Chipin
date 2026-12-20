package com.chipin.chipin.service;

import java.util.List;
import java.util.function.Function;

/**
 * Which group a bill belongs to, and who can be picked as payer or sharer on the bills page.
 * Pure logic with no database, so it can be unit tested.
 */
public record BillWorkspace(String groupId, List<String> members) {

    /** Group id used by the built-in demo group (Afifa, Mufliha, Musarrat, Sayma). */
    public static final String DEMO_GROUP_ID = "group_01";

    /**
     * Picks the workspace for the signed-in member.
     *
     * @param workspaceKey   the active workspace in the session: "grp_..." for a group, "personal_..." otherwise
     * @param displayName    the signed-in member's display name
     * @param demoMembers    the configured demo group (chipin.group.members)
     * @param membersOfGroup looks up the display names of a real group's members by workspace key
     */
    public static BillWorkspace choose(String workspaceKey, String displayName,
                                       List<String> demoMembers,
                                       Function<String, List<String>> membersOfGroup) {
        String user = displayName == null ? "" : displayName.trim();

        // 1. A real group the member created or joined: its own members, its own bills.
        if (workspaceKey != null && workspaceKey.startsWith("grp_")) {
            List<String> members = membersOfGroup.apply(workspaceKey);
            if (members != null && !members.isEmpty()) {
                return new BillWorkspace(workspaceKey, List.copyOf(members));
            }
        }

        // 2. A member of the built-in demo group keeps working with it, so the ledger and debts stay consistent.
        boolean inDemoGroup = demoMembers.stream().anyMatch(m -> m.equalsIgnoreCase(user));
        if (inDemoGroup) {
            return new BillWorkspace(DEMO_GROUP_ID, List.copyOf(demoMembers));
        }

        // 3. Anyone else works alone in their personal workspace until they create a group.
        String id = (workspaceKey == null || workspaceKey.isBlank())
                ? "personal_" + user.toLowerCase()
                : workspaceKey;
        return new BillWorkspace(id, user.isEmpty() ? List.of() : List.of(user));
    }

    public boolean hasMember(String name) {
        return name != null && members.stream().anyMatch(m -> m.equalsIgnoreCase(name.trim()));
    }
}
