package com.example.todo.service;

import com.example.todo.exception.ApiException;
import tools.jackson.databind.JsonNode;

/**
 * title 与 body 的校验：必须是 JSON 字符串，去除首尾空白后长度在范围内（按 Unicode 码点计数）。
 * 返回值是去除首尾空白后的值，也就是要保存的值。
 */
public final class TitleValidator {

    public static final int MAX_CODE_POINTS = 200;
    public static final int MAX_BODY_CODE_POINTS = 2000;

    private TitleValidator() {
    }

    public static String requireValid(JsonNode title) {
        if (title == null || title.isMissingNode() || title.isNull()) {
            throw ApiException.invalidTitle("title 不能为空");
        }
        if (!title.isString()) {
            throw ApiException.invalidTitle("title 必须是字符串");
        }
        String trimmed = trimJsWhitespace(title.asString());
        if (trimmed.isEmpty()) {
            throw ApiException.invalidTitle("title 不能为空");
        }
        if (trimmed.codePointCount(0, trimmed.length()) > MAX_CODE_POINTS) {
            throw ApiException.invalidTitle("title 长度不能超过 200 个字符");
        }
        return trimmed;
    }

    /**
     * body 的校验（契约第 3、5 节）：出现时必须是 JSON 字符串或 null；
     * null 表示清空详情（返回 null）；字符串去空白后长度 1–2000。
     */
    public static String requireValidBody(JsonNode body) {
        if (body == null || body.isMissingNode() || body.isNull()) {
            return null;
        }
        if (!body.isString()) {
            throw ApiException.invalidBody("body 必须是字符串或 null");
        }
        String trimmed = trimJsWhitespace(body.asString());
        if (trimmed.isEmpty()) {
            throw ApiException.invalidBody("body 不能为空");
        }
        if (trimmed.codePointCount(0, trimmed.length()) > MAX_BODY_CODE_POINTS) {
            throw ApiException.invalidBody("body 长度不能超过 2000 个字符");
        }
        return trimmed;
    }

    /**
     * 按 JavaScript String.prototype.trim 的字符集去除首尾空白，
     * 让服务端的校验和前端的校验对同一段输入得出相同结果。
     * <p>
     * 该字符集是 ECMAScript 规定的 WhiteSpace 与 LineTerminator：
     * U+0009–U+000D、U+0020、U+00A0、U+1680、U+2000–U+200A、U+2028、U+2029、
     * U+202F、U+205F、U+3000、U+FEFF。Java 自带的 trim()/strip() 与之不同，
     * 不能用来代替。
     */
    public static String trimJsWhitespace(String value) {
        int start = 0;
        int end = value.length();
        while (start < end) {
            int codePoint = value.codePointAt(start);
            if (!isJsWhitespace(codePoint)) {
                break;
            }
            start += Character.charCount(codePoint);
        }
        while (end > start) {
            int codePoint = value.codePointBefore(end);
            if (!isJsWhitespace(codePoint)) {
                break;
            }
            end -= Character.charCount(codePoint);
        }
        return value.substring(start, end);
    }

    private static boolean isJsWhitespace(int codePoint) {
        return (codePoint >= 0x0009 && codePoint <= 0x000D)
                || codePoint == 0x0020
                || codePoint == 0x00A0
                || codePoint == 0x1680
                || (codePoint >= 0x2000 && codePoint <= 0x200A)
                || codePoint == 0x2028
                || codePoint == 0x2029
                || codePoint == 0x202F
                || codePoint == 0x205F
                || codePoint == 0x3000
                || codePoint == 0xFEFF;
    }
}
