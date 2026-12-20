package com.chipin.chipin.controller;

import com.chipin.chipin.service.BillWorkspace;
import com.chipin.chipin.service.BillWorkspaceService;
import com.chipin.chipin.service.ItemizedBillService;
import jakarta.servlet.http.HttpSession;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

// Feature 2: Itemized Receipt Splitting with Proportional Tax and Tip Allocation
// The signed-in member, their group and the group's real members all come from the login session,
// never from the URL and never from a fixed list.
@Controller
@RequestMapping("/bills")
public class ItemizedBillController {

    private final ItemizedBillService billService;
    private final BillWorkspaceService workspaces;
    private final CurrentUserAdvice userAdvice;

    public ItemizedBillController(ItemizedBillService billService,
                                  BillWorkspaceService workspaces,
                                  CurrentUserAdvice userAdvice) {
        this.billService = billService;
        this.workspaces = workspaces;
        this.userAdvice = userAdvice;
    }

    private BillWorkspace workspace(HttpSession session) {
        return workspaces.resolve(userAdvice.resolveGroupId(session), userAdvice.resolveCurrentUser(session));
    }

    @GetMapping
    public String viewBillsPage(HttpSession session, Model model) {
        BillWorkspace ws = workspace(session);
        model.addAttribute("bills", billService.getGroupBillViews(ws.groupId()));
        model.addAttribute("members", ws.members());
        model.addAttribute("today", LocalDate.now());
        return "bills";
    }

    @PostMapping("/create")
    public String createBill(@RequestParam String title,
                             @RequestParam String paidByUserId,
                             @RequestParam(required = false)
                             @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate billDate,
                             @RequestParam(required = false) BigDecimal tax,
                             @RequestParam(required = false) BigDecimal serviceCharge,
                             @RequestParam(required = false) BigDecimal tip,
                             @RequestParam(required = false) BigDecimal discount,
                             HttpSession session,
                             RedirectAttributes redirectAttributes) {
        try {
            BillWorkspace ws = workspace(session);
            if (!ws.hasMember(paidByUserId)) {
                throw new IllegalArgumentException("The person who paid must be a member of this group.");
            }
            billService.createBill(ws.groupId(), paidByUserId.trim(), title, billDate,
                    tax, serviceCharge, tip, discount);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Bill created! Now add the items and choose who shared each one.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/bills";
    }

    // Bill and item ids come from the URL, so each action first checks they belong to the member's own group.
    private BillWorkspace billWorkspace(HttpSession session, Long billId) {
        BillWorkspace ws = workspace(session);
        billService.requireBillInGroup(billId, ws.groupId());
        return ws;
    }

    private BillWorkspace itemWorkspace(HttpSession session, Long itemId) {
        BillWorkspace ws = workspace(session);
        billService.requireItemInGroup(itemId, ws.groupId());
        return ws;
    }

    private void requireMembers(BillWorkspace ws, List<String> names) {
        if (names != null && !names.stream().allMatch(ws::hasMember)) {
            throw new IllegalArgumentException("Everyone sharing an item must be a member of this group.");
        }
    }

    @PostMapping("/{id}/items")
    public String addItem(@PathVariable Long id,
                          @RequestParam String name,
                          @RequestParam BigDecimal amount,
                          @RequestParam(required = false) List<String> assignees,
                          HttpSession session,
                          RedirectAttributes redirectAttributes) {
        try {
            requireMembers(billWorkspace(session, id), assignees);
            billService.addItem(id, name, amount, assignees);
            redirectAttributes.addFlashAttribute("successMessage", "Item added to the bill.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/bills";
    }

    @PostMapping("/items/{itemId}/edit")
    public String editItem(@PathVariable Long itemId,
                           @RequestParam String name,
                           @RequestParam BigDecimal amount,
                           @RequestParam(required = false) List<String> assignees,
                           HttpSession session,
                           RedirectAttributes redirectAttributes) {
        try {
            requireMembers(itemWorkspace(session, itemId), assignees);
            billService.updateItem(itemId, name, amount, assignees);
            redirectAttributes.addFlashAttribute("successMessage", "Item updated.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/bills";
    }

    @PostMapping("/items/{itemId}/delete")
    public String removeItem(@PathVariable Long itemId,
                             HttpSession session,
                             RedirectAttributes redirectAttributes) {
        try {
            itemWorkspace(session, itemId);
            billService.removeItem(itemId);
            redirectAttributes.addFlashAttribute("successMessage", "Item removed.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/bills";
    }

    @PostMapping("/{id}/extras")
    public String updateExtras(@PathVariable Long id,
                               @RequestParam(required = false) BigDecimal tax,
                               @RequestParam(required = false) BigDecimal serviceCharge,
                               @RequestParam(required = false) BigDecimal tip,
                               @RequestParam(required = false) BigDecimal discount,
                               HttpSession session,
                               RedirectAttributes redirectAttributes) {
        try {
            billWorkspace(session, id);
            billService.updateExtras(id, tax, serviceCharge, tip, discount);
            redirectAttributes.addFlashAttribute("successMessage", "Tax, tip and discount updated.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/bills";
    }

    @PostMapping("/{id}/finalize")
    public String finalizeBill(@PathVariable Long id,
                               HttpSession session,
                               RedirectAttributes redirectAttributes) {
        try {
            billWorkspace(session, id);
            billService.finalizeBill(id);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Bill finalized! Each member's share was saved and the expense was logged to the group ledger.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/bills";
    }

    @PostMapping("/{id}/delete")
    public String deleteDraft(@PathVariable Long id,
                              HttpSession session,
                              RedirectAttributes redirectAttributes) {
        try {
            billWorkspace(session, id);
            billService.deleteDraft(id);
            redirectAttributes.addFlashAttribute("successMessage", "Draft bill deleted.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/bills";
    }
}
