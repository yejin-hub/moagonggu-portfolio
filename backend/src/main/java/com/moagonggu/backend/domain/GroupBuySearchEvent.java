package com.moagonggu.backend.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "group_buy_search_events", uniqueConstraints = @UniqueConstraint(
    name = "uk_group_buy_search_daily", columnNames = {"searcher_hash", "normalized_query", "searched_on"}))
public class GroupBuySearchEvent {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(name = "query_text", nullable = false, length = 200)
    private String queryText;
    @Column(name = "normalized_query", nullable = false, length = 200)
    private String normalizedQuery;
    @Column(name = "searcher_hash", nullable = false, length = 64)
    private String searcherHash;
    @Column(name = "searched_on", nullable = false)
    private LocalDate searchedOn;
    @Column(name = "searched_at", nullable = false)
    private Instant searchedAt;

    protected GroupBuySearchEvent() {}
    public GroupBuySearchEvent(String queryText, String normalizedQuery, String searcherHash,
            LocalDate searchedOn, Instant searchedAt) {
        this.queryText = queryText; this.normalizedQuery = normalizedQuery; this.searcherHash = searcherHash;
        this.searchedOn = searchedOn; this.searchedAt = searchedAt;
    }
    public UUID getId() { return id; }
    public String getQueryText() { return queryText; }
    public String getNormalizedQuery() { return normalizedQuery; }
    public String getSearcherHash() { return searcherHash; }
    public LocalDate getSearchedOn() { return searchedOn; }
    public Instant getSearchedAt() { return searchedAt; }
}
