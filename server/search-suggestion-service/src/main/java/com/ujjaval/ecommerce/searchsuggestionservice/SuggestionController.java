package com.ujjaval.ecommerce.searchsuggestionservice;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

@RestController
public class SuggestionController {

    private final SuggestionIndex index;

    public SuggestionController(SuggestionIndex index) {
        this.index = index;
    }

    /** Type-ahead suggestions; an empty q returns popular categories. */
    @GetMapping("/suggestions")
    public List<Suggestion> suggestions(@RequestParam(defaultValue = "") String q) {
        return index.suggest(q.length() > 100 ? q.substring(0, 100) : q);
    }

    @Bean
    static WebMvcConfigurer corsConfigurer(@Value("${cors.allowed-origins}") String origins) {
        return new WebMvcConfigurer() {
            @Override
            public void addCorsMappings(CorsRegistry registry) {
                registry.addMapping("/**").allowedOrigins(origins.split("\\s*,\\s*")).allowedMethods("GET");
            }
        };
    }
}
