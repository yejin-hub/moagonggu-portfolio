package com.moagonggu.backend.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "order_inquiries")
public class OrderInquiry extends AuditableEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private GroupBuyOrder order;

    @Column(name = "question_content", nullable = false, length = 3000)
    private String questionContent;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "answered_by")
    private User answeredBy;

    @Column(name = "answer_content", length = 3000)
    private String answerContent;

    @Column(name = "answered_at")
    private Instant answeredAt;

    protected OrderInquiry() {}

    public OrderInquiry(GroupBuyOrder order, String questionContent) {
        this.order = order;
        this.questionContent = questionContent.strip();
    }

    public void answer(User leader, String content, Instant now) {
        if (answeredAt != null) throw new IllegalStateException("Inquiry already answered");
        answeredBy = leader;
        answerContent = content.strip();
        answeredAt = now;
    }

    public UUID getId() { return id; }
    public GroupBuyOrder getOrder() { return order; }
    public String getQuestionContent() { return questionContent; }
    public User getAnsweredBy() { return answeredBy; }
    public String getAnswerContent() { return answerContent; }
    public Instant getAnsweredAt() { return answeredAt; }
}
