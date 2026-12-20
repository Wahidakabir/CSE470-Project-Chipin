package com.chipin.chipin;

import com.chipin.chipin.controller.SidebarSummaryAdvice;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// The sidebar summary is only worked out for a browser opening a page, not for background requests.
class SidebarSummaryAdviceTest {

    private MockHttpServletRequest request(String method, String accept) {
        MockHttpServletRequest r = new MockHttpServletRequest(method, "/debts");
        if (accept != null) {
            r.addHeader("Accept", accept);
        }
        return r;
    }

    @Test
    void aBrowserOpeningAPageGetsTheSummary() {
        assertTrue(SidebarSummaryAdvice.wantsHtmlPage(
                request("GET", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")));
    }

    @Test
    void backgroundJsonRequestsDoNot() {
        assertFalse(SidebarSummaryAdvice.wantsHtmlPage(request("GET", "application/json")));
        assertFalse(SidebarSummaryAdvice.wantsHtmlPage(request("GET", "*/*")));
        assertFalse(SidebarSummaryAdvice.wantsHtmlPage(request("GET", null)));
    }

    @Test
    void formPostsDoNot() {
        assertFalse(SidebarSummaryAdvice.wantsHtmlPage(request("POST", "text/html")));
    }
}
