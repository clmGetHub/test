package com.example.todo.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.todo.exception.ApiException;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

class TitleValidatorTest {

    private static final String EMOJI = "😀";

    /** ECMAScript 规定的全部空白字符：WhiteSpace + LineTerminator。 */
    private static final String JS_WHITESPACE =
            "\t\n\u000B\f\r              "
                    + "    　﻿";

    private final JsonMapper mapper = JsonMapper.builder().build();

    private String validate(String json) {
        return TitleValidator.requireValid(mapper.readTree(json).get("title"));
    }

    @Test
    void acceptsStringTitleAndReturnsItTrimmed() {
        assertThat(validate("{\"title\":\"  买牛奶 \"}")).isEqualTo("买牛奶");
    }

    @ParameterizedTest
    @ValueSource(strings = { "{}", "{\"title\":null}", "{\"title\":1}", "{\"title\":false}",
            "{\"title\":[]}", "{\"title\":{}}" })
    void rejectsMissingOrNonStringTitle(String json) {
        assertThatThrownBy(() -> validate(json))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("title");
    }

    @ParameterizedTest
    @ValueSource(strings = { "", " ", "\t\n\r", " ", " ", "      ",
            " ", " ", " ", " ", "　", "﻿" })
    void rejectsTitleThatIsBlankAfterTrimming(String title) {
        String json = mapper.writeValueAsString(Map.of("title", title));

        assertThatThrownBy(() -> validate(json)).isInstanceOf(ApiException.class);
    }

    @Test
    void countsLengthByCodePoint() {
        assertThat(validate("{\"title\":\"" + EMOJI.repeat(200) + "\"}")).hasSize(400);
        assertThatThrownBy(() -> validate("{\"title\":\"" + EMOJI.repeat(201) + "\"}"))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void trimsTheJavaScriptWhitespaceSet() {
        assertThat(TitleValidator.trimJsWhitespace(JS_WHITESPACE + "买牛奶" + JS_WHITESPACE)).isEqualTo("买牛奶");
    }

    @Test
    void doesNotTrimCharactersOutsideTheJavaScriptWhitespaceSet() {
        // U+001C–U+001F 不属于 JS 的空白字符集。
        String controls = "\u001C\u001D\u001E\u001F";

        assertThat(TitleValidator.trimJsWhitespace(controls + "买牛奶" + controls))
                .isEqualTo(controls + "买牛奶" + controls);
    }

    @Test
    void trimsOnlyAtBothEnds() {
        assertThat(TitleValidator.trimJsWhitespace(" 买 牛奶 ")).isEqualTo("买 牛奶");
    }

    @Test
    void trimmingEmptyStringGivesEmptyString() {
        assertThat(TitleValidator.trimJsWhitespace("")).isEmpty();
    }
}
