package com.goosedoodle;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class AssetFilter implements Filter {
    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        if (request instanceof HttpServletRequest req && response instanceof HttpServletResponse res) {
            String uri = req.getRequestURI();
            String resource = null;
            String type = null;
            if ("/favicon.svg".equals(uri)) {
                resource = "/META-INF/resources/favicon.svg";
                type = "image/svg+xml; charset=utf-8";
            } else if (uri.startsWith("/avatars/")) {
                String name = uri.substring("/avatars/".length());
                if (name.matches("[A-Za-z0-9_-]+\\.png") && !name.contains("..")) {
                    resource = "/META-INF/resources/avatars/" + name;
                    type = "image/png";
                } else {
                    notFound(req, res);
                    return;
                }
            }
            if (resource != null) {
                try (InputStream in = AssetFilter.class.getResourceAsStream(resource)) {
                    if (in == null) {
                        notFound(req, res);
                        return;
                    }
                    res.setStatus(200);
                    res.setContentType(type);
                    res.setHeader("Cache-Control", "no-cache");
                    res.setHeader("X-Content-Type-Options", "nosniff");
                    if (!"HEAD".equalsIgnoreCase(req.getMethod())) {
                        try (OutputStream out = res.getOutputStream()) {
                            in.transferTo(out);
                        }
                    }
                }
                return;
            }
        }
        chain.doFilter(request, response);
    }

    private static void notFound(HttpServletRequest req, HttpServletResponse res) throws IOException {
        res.setStatus(404);
        res.setContentType("text/plain; charset=utf-8");
        if (!"HEAD".equalsIgnoreCase(req.getMethod())) res.getWriter().write("Not found");
    }
}
