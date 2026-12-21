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
     * Picks the workspace for the signed-in member. Personal money is never shared:
     * outside a group, the only member is the user.
     *
     * @param workspaceKey   the active workspace in the session: "grp_..." for a group, "personal_..." otherwise
     * @param displayName    the signed-in member's display name
     * @param membersOfGroup looks up the display names of a real group's members by workspace key
     */
    public static BillWorkspace choose(String workspaceKey, String displayName,
                                       Function<String, List<String>> membersOfGroup) {
        String user = displayName == null ? "" : displayName.trim();

        // A group is only usable by its own members.
        if (workspaceKey != null && workspaceKey.startsWith("grp_")) {
            List<String> members = membersOfGroup.apply(workspaceKey);
            if (members != null && members.stream().anyMatch(m -> m.equalsIgnoreCase(user))) {
                return new BillWorkspace(workspaceKey, List.copyOf(members));
            }
            return new BillWorkspace("none", List.of());
        }

        String id = (workspaceKey == null || workspaceKey.isBlank())
                ? "personal_" + user.toLowerCase()
                : workspaceKey;
        return new BillWorkspace(id, user.isEmpty() ? List.of() : List.of(user));
    }

    /** The member's name as the group spells it. Rejects people who are not in the group. */
    public String requireMember(String name) {
        return members.stream()
                .filter(m -> name != null && m.equalsIgnoreCase(name.trim()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Only members of this group can do that."));
    }

    public boolean hasMember(String name) {
        return name != null && members.stream().anyMatch(m -> m.equalsIgnoreCase(name.trim()));
    }
}
