package com.example.todo.config;

import com.example.todo.common.ApiJson;
import com.example.todo.exception.ApiErrorCode;
import com.example.todo.exception.ApiException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 本服务只有 GET、POST、DELETE、PATCH 四个接口（HEAD 按 HTTP 语义等同于 GET）。
 * 其余方法一律按契约答 404 NOT_FOUND，而不是让容器答 405、501 或 TRACE 的 200。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class MethodMismatchFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String method = request.getMethod();
        if ("GET".equals(method) || "POST".equals(method) || "DELETE".equals(method)
                || "PATCH".equals(method) || "HEAD".equals(method)) {
            filterChain.doFilter(request, response);
            return;
        }
        ApiJson.respondError(response, HttpStatus.NOT_FOUND, ApiErrorCode.NOT_FOUND, ApiException.NOT_FOUND_MESSAGE);
    }
}
