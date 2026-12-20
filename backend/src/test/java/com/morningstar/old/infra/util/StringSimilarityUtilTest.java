package com.morningstar.old.infra.util;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

public class StringSimilarityUtilTest {
    @Test
    public void testBestMatch() {
        System.out.println(StringSimilarityUtil.bestMatch("国企", Arrays.asList("国有企业", "央企")));
        System.out.println(StringSimilarityUtil.bestMatch("个体户", Arrays.asList("个体工商户", "央企")));
        System.out.println(StringSimilarityUtil.bestMatch("国家", Arrays.asList("国家机关", "国家机关、党的机关及人民团体")));
        System.out.println(StringSimilarityUtil.bestMatch("无锡小天才公司", Arrays.asList("无锡小天才有限公司", "小天才公司")));
        System.out.println(StringSimilarityUtil.bestMatch("有", Arrays.asList("是", "否")));
    }

    @Test
    public void testBestMatchTopK() {
        List<String> candidates = Arrays.asList("xyz", "ab", "abcd", "abc");

        List<StringSimilarityUtil.Match> matches =
                StringSimilarityUtil.bestMatch("abc", candidates, 3);

        assertThat(matches).extracting(StringSimilarityUtil.Match::getValue)
                .containsExactly("abc", "abcd", "ab");
        assertThat(StringSimilarityUtil.bestMatch("abc", candidates))
                .isEqualTo(StringSimilarityUtil.bestMatch("abc", candidates, 1).get(0));
    }

    @Test
    public void testBestMatchTopKLimitsResultSize() {
        List<StringSimilarityUtil.Match> matches =
                StringSimilarityUtil.bestMatch("abc", Arrays.asList("ab", "abc"), 10);

        assertThat(matches).hasSize(2);
    }

    @Test
    public void testBestMatchTopKKeepsCandidateOrderForSameScore() {
        List<StringSimilarityUtil.Match> matches =
                StringSimilarityUtil.bestMatch("abc", Arrays.asList("abd", "abe"), 2);

        assertThat(matches.get(0).getConfidence()).isEqualTo(matches.get(1).getConfidence());
        assertThat(matches).extracting(StringSimilarityUtil.Match::getValue)
                .containsExactly("abd", "abe");
    }

    @Test
    public void testBestMatchTopKRejectsNonPositiveLimit() {
        assertThatThrownBy(() -> StringSimilarityUtil.bestMatch("abc", Arrays.asList("abc"), 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("topK");
    }

    @Test
    public void testBestMatchTopKReturnsEmptyForInvalidInput() {
        assertThat(StringSimilarityUtil.bestMatch(" ", Arrays.asList("abc"), 3)).isEmpty();
        assertThat(StringSimilarityUtil.bestMatch("abc", null, 3)).isEmpty();
        assertThat(StringSimilarityUtil.bestMatch(" ", Arrays.asList("abc"))).isNull();
    }
}
