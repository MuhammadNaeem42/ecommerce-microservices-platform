package com.ujjaval.ecommerce.searchsuggestionservice;

import com.ujjaval.ecommerce.searchsuggestionservice.SearchTerms.Pair;
import com.ujjaval.ecommerce.searchsuggestionservice.SearchTerms.Ref;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"catalog.base-url=http://catalog.invalid", "suggestions.refresh-interval-ms=3600000"})
@AutoConfigureMockMvc
class SuggestionIndexTest {

    @Autowired
    private SuggestionIndex index;

    @Autowired
    private MockMvc mvc;

    private void load() {
        Ref women = new Ref(1L, "Women", "women");
        Ref dresses = new Ref(2L, "Summer Dresses", "summer-dresses");
        Ref acme = new Ref(3L, "Acme & Co", "acme-co");
        index.rebuild(new SearchTerms(List.of(women), List.of(dresses), List.of(acme),
                List.of(new Pair(women, dresses)), List.of(new Pair(women, acme)),
                List.of("Linen Wrap Dress", "Silk Maxi Dress")));
    }

    @Test
    void matchesWordPrefixesInAnyOrder() {
        load();
        assertThat(index.suggest("dres")).extracting(Suggestion::label)
                .containsExactly("Summer Dresses", "Women Summer Dresses", "Linen Wrap Dress", "Silk Maxi Dress");
        assertThat(index.suggest("dresses wom")).singleElement()
                .satisfies(s -> assertThat(s.query()).isEqualTo("department=women&category=summer-dresses"));
        assertThat(index.suggest("acme")).first()
                .satisfies(s -> assertThat(s.query()).isEqualTo("brand=acme-co"));
        assertThat(index.suggest("linen")).singleElement()
                .satisfies(s -> assertThat(s.query()).isEqualTo("q=Linen+Wrap+Dress"));
        assertThat(index.suggest("zzz")).isEmpty();
    }

    @Test
    void endpointReturnsPopularCategoriesForEmptyQuery() throws Exception {
        load();
        mvc.perform(get("/suggestions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].label").value("Summer Dresses"));
        mvc.perform(get("/suggestions").param("q", "silk"))
                .andExpect(jsonPath("$[0].kind").value("product"));
    }

    @Test
    void unreachableCatalogKeepsTheCurrentIndex() {
        load();
        index.refresh();
        assertThat(index.suggest("women")).isNotEmpty();
    }
}
