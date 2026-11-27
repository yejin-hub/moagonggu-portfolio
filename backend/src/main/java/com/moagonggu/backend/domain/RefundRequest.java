package com.moagonggu.backend.domain;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity @Table(name="refund_requests")
public class RefundRequest extends AuditableEntity {
    public enum Status{REQUESTED,REVIEWING,COMPLETED,REJECTED}
    @Id @GeneratedValue(strategy=GenerationType.UUID) private UUID id;
    @OneToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="order_id",unique=true,nullable=false) private GroupBuyOrder order;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=20) private Status status;
    private boolean latePayment;
    @Column(precision=12,scale=2,nullable=false) private BigDecimal requestedAmount;
    @Column(precision=12,scale=2) private BigDecimal verifiedReceivedAmount;
    @Column(nullable=false,length=500) private String reason;
    @Column(columnDefinition="text") private String accountCiphertext;
    @Column(length=80) private String accountKeyId;
    private Instant receiptVerifiedAt;
    private UUID receiptVerifiedBy;
    private Instant processedAt;
    private UUID processedBy;
    @Column(length=500) private String decisionReason;
    private boolean transferAcknowledged;
    protected RefundRequest(){}
    public RefundRequest(GroupBuyOrder order,String reason,String encrypted,String keyId){
        this.order=order;this.reason=reason;accountCiphertext=encrypted;accountKeyId=keyId;status=Status.REQUESTED;
        latePayment=order.getStatus()==com.moagonggu.backend.domain.enums.OrderStatus.CANCELLED;requestedAmount=order.getTotalAmount();
    }
    public UUID getId(){return id;} public GroupBuyOrder getOrder(){return order;} public Status getStatus(){return status;}
    public boolean isLatePayment(){return latePayment;} public BigDecimal getRequestedAmount(){return requestedAmount;}
    public BigDecimal getVerifiedReceivedAmount(){return verifiedReceivedAmount;} public String getReason(){return reason;}
    @com.fasterxml.jackson.annotation.JsonIgnore public String getAccountCiphertext(){return accountCiphertext;}
    @com.fasterxml.jackson.annotation.JsonIgnore public String getAccountKeyId(){return accountKeyId;}
    public Instant getReceiptVerifiedAt(){return receiptVerifiedAt;} public Instant getProcessedAt(){return processedAt;}
    public UUID getProcessedBy(){return processedBy;} public UUID getReceiptVerifiedBy(){return receiptVerifiedBy;}
    public String getDecisionReason(){return decisionReason;} public boolean isTransferAcknowledged(){return transferAcknowledged;}
    public void review(BigDecimal amount,UUID leader,Instant now){
        if(status!=Status.REQUESTED)throw new IllegalStateException("Refund already reviewed");
        verifiedReceivedAmount=amount;receiptVerifiedBy=leader;receiptVerifiedAt=now;status=Status.REVIEWING;
    }
    public void complete(UUID leader,String note,Instant now){
        if(status!=Status.REVIEWING||receiptVerifiedAt==null||verifiedReceivedAmount==null)throw new IllegalStateException("Payment must be manually verified");
        status=Status.COMPLETED;transferAcknowledged=true;finish(leader,note,now);
    }
    public void reject(UUID leader,String note,Instant now){
        if(status!=Status.REQUESTED&&status!=Status.REVIEWING)throw new IllegalStateException("Refund already processed");
        status=Status.REJECTED;finish(leader,note,now);
    }
    private void finish(UUID leader,String note,Instant now){processedBy=leader;decisionReason=note;processedAt=now;accountCiphertext=null;accountKeyId=null;}
    public void eraseAccount(){accountCiphertext=null;accountKeyId=null;}
}
