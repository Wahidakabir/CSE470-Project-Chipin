package com.chipin.chipin.config;

import com.chipin.chipin.controller.CurrentUserAdvice;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class SessionAuthInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        String path = request.getRequestURI();
        if (path == null
                || path.equals("/login")
                || path.equals("/register")
                || path.equals("/forgot-password")
                || path.equals("/reset-password")
                || path.equals("/logout")
                || path.equals("/error")
                || path.startsWith("/css/")
                || path.startsWith("/js/")
                || path.startsWith("/images/")
                || path.startsWith("/webjars/")) {
            return true;
        }

        HttpSession session = request.getSession(false);
        // An admin may also open the anomaly review page.
        if (path.equals(request.getContextPath() + "/anomalies") && session != null
                && session.getAttribute(AdminAuthInterceptor.SESSION_ADMIN) != null) {
            return true;
        }
        boolean loggedIn = session != null && session.getAttribute(CurrentUserAdvice.SESSION_USERNAME) != null;
        if (!loggedIn) {
            response.sendRedirect(request.getContextPath() + "/login");
            return false;
        }
        return true;
    }
}