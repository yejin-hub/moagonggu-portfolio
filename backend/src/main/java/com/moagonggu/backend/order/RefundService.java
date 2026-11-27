package com.moagonggu.backend.order;

import com.moagonggu.backend.domain.*;
import com.moagonggu.backend.domain.enums.*;
import com.moagonggu.backend.repository.*;
import com.moagonggu.backend.groupbuy.CurrentUserResolver;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service @Transactional(readOnly=true)
public class RefundService {
    public record Create(@NotBlank @Size(max=80) String bankName,@NotBlank @Pattern(regexp="[0-9 -]{6,64}") String accountNumber,
        @NotBlank @Size(max=80) String accountHolder,@NotBlank @Size(max=500) String reason){
        @Override public String toString(){return "RefundCreate[REDACTED]";}
    }
    public record Review(@NotNull @DecimalMin("0.01") @Digits(integer=10,fraction=2) BigDecimal receivedAmount,boolean receiptConfirmed){}
    public record Decision(@NotBlank @Size(max=500) String reason,boolean transferConfirmed){}
    public record Summary(UUID orderId,String participantNickname,RefundRequest.Status status,boolean latePayment,BigDecimal requestedAmount,BigDecimal verifiedReceivedAmount,
        Instant requestedAt,Instant receiptVerifiedAt,UUID receiptVerifiedBy,Instant processedAt,UUID processedBy,String reason,String decisionReason,boolean transferAcknowledged){}
    public record Detail(Summary refund,RefundAccountCipher.Account account,boolean enabled){}
    private final GroupBuyOrderRepository orders;private final RefundRequestRepository refunds;private final GroupBuyRepository groups;
    private final ShipmentRepository shipments;private final CurrentUserResolver users;private final RefundAccountCipher cipher;private final OrderService orderService;
    public RefundService(GroupBuyOrderRepository orders,RefundRequestRepository refunds,GroupBuyRepository groups,ShipmentRepository shipments,CurrentUserResolver users,RefundAccountCipher cipher,OrderService orderService){
        this.orders=orders;this.refunds=refunds;this.groups=groups;this.shipments=shipments;this.users=users;this.cipher=cipher;this.orderService=orderService;
    }
    private GroupBuyOrder locked(UUID id){return orders.lockById(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));}
    private void leader(GroupBuyOrder order,User user){if(!order.getGroupBuy().getLeader().getId().equals(user.getId()))throw new ResponseStatusException(HttpStatus.FORBIDDEN);}
    private void beforeShipment(UUID id){
        var shipment=shipments.findByOrder_Id(id).orElseThrow(()->new ResponseStatusException(HttpStatus.CONFLICT));
        if(shipment.getStatus()!=ShipmentStatus.PREPARING)throw new ResponseStatusException(HttpStatus.CONFLICT,"발송 이후 환불·반품은 별도 협의가 필요합니다.");
    }
    private RefundRequest required(UUID id){return refunds.findByOrder_Id(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));}
    @Transactional public Detail create(UUID id,Create request,Authentication auth){
        User user=users.requireConfigured(auth);GroupBuyOrder order=locked(id);
        if(!order.getParticipant().getId().equals(user.getId()))throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if(order.getStatus()!=OrderStatus.CONFIRMED&&order.getStatus()!=OrderStatus.CANCELLED)throw new ResponseStatusException(HttpStatus.CONFLICT,"입금 확인된 주문 또는 취소 후 입금한 주문만 환불을 요청할 수 있습니다.");
        if(order.getStatus()==OrderStatus.CONFIRMED)beforeShipment(id);
        if(order.getTotalAmount().signum()<=0||refunds.findByOrder_Id(id).isPresent())throw new ResponseStatusException(HttpStatus.CONFLICT,"이미 환불 요청이 있거나 환불 대상 금액이 없습니다.");
        if(request.bankName()==null||request.bankName().isBlank()||request.bankName().length()>80||request.accountHolder()==null||request.accountHolder().isBlank()||request.accountHolder().length()>80
            ||request.accountNumber()==null||!request.accountNumber().matches("[0-9 -]{6,64}")||request.accountNumber().replaceAll("[^0-9]","").length()<6
            ||request.reason()==null||request.reason().isBlank()||request.reason().length()>500)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"환불 계좌와 사유를 확인해 주세요.");
        var account=new RefundAccountCipher.Account(request.bankName().strip(),request.accountNumber().strip(),request.accountHolder().strip());
        var saved=refunds.save(new RefundRequest(order,request.reason().strip(),cipher.encrypt(id,account),cipher.keyId()));
        return new Detail(summary(saved),account,cipher.available());
    }
    public Detail detail(UUID id,Authentication auth){
        User user=users.requireConfigured(auth);var order=orders.findById(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
        if(!order.getParticipant().getId().equals(user.getId()))leader(order,user);
        return refunds.findByOrder_Id(id).map(refund->new Detail(summary(refund),cipher.decrypt(id,refund.getAccountKeyId(),refund.getAccountCiphertext()),cipher.available())).orElseGet(()->new Detail(null,null,cipher.available()));
    }
    public List<Summary> list(UUID groupId,Authentication auth){
        User user=users.requireConfigured(auth);var group=groups.findByIdAndDeletedAtIsNull(groupId).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
        if(!group.getLeader().getId().equals(user.getId()))throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return refunds.findByOrder_GroupBuy_IdOrderByCreatedAtDesc(groupId).stream().map(this::summary).toList();
    }
    @Transactional public Summary review(UUID id,Review request,Authentication auth){
        User user=users.requireConfigured(auth);var order=locked(id);leader(order,user);var refund=required(id);
        if(refund.getStatus()!=RefundRequest.Status.REQUESTED||!request.receiptConfirmed()||request.receivedAmount()==null||request.receivedAmount().signum()<=0||request.receivedAmount().scale()>2
            ||request.receivedAmount().compareTo(order.getTotalAmount())>0)throw new ResponseStatusException(HttpStatus.CONFLICT,"실제 입금액 확인이 필요합니다. 주문 금액 이내에서 확인해 주세요.");
        if(!refund.isLatePayment()&&request.receivedAmount().compareTo(order.getTotalAmount())!=0)throw new ResponseStatusException(HttpStatus.CONFLICT,"입금 확인 주문은 전액 환불만 지원합니다.");
        refund.review(request.receivedAmount(),user.getId(),Instant.now());return summary(refund);
    }
    @Transactional public Summary complete(UUID id,Decision request,Authentication auth){
        User user=users.requireConfigured(auth);var order=locked(id);leader(order,user);var refund=required(id);validateDecision(request);
        if(refund.getStatus()!=RefundRequest.Status.REVIEWING||refund.getReceiptVerifiedAt()==null||refund.getVerifiedReceivedAmount()==null||!request.transferConfirmed())
            throw new ResponseStatusException(HttpStatus.CONFLICT,"입금 확인과 실제 환불 이체 확인 후에만 완료할 수 있습니다.");
        if(refund.isLatePayment()){
            if(order.getStatus()!=OrderStatus.CANCELLED)throw new ResponseStatusException(HttpStatus.CONFLICT);
        }else{beforeShipment(id);orderService.completePaidRefund(order);}
        refund.complete(user.getId(),request.reason().strip(),Instant.now());return summary(refund);
    }
    @Transactional public Summary reject(UUID id,Decision request,Authentication auth){
        User user=users.requireConfigured(auth);var order=locked(id);leader(order,user);var refund=required(id);validateDecision(request);
        if(refund.getStatus()!=RefundRequest.Status.REQUESTED&&refund.getStatus()!=RefundRequest.Status.REVIEWING)throw new ResponseStatusException(HttpStatus.CONFLICT);
        refund.reject(user.getId(),request.reason().strip(),Instant.now());return summary(refund);
    }
    private void validateDecision(Decision request){if(request.reason()==null||request.reason().isBlank()||request.reason().length()>500)throw new ResponseStatusException(HttpStatus.BAD_REQUEST);}
    @Transactional public void eraseExpiredAccount(UUID id,Instant cutoff){
        locked(id);var refund=required(id);
        if(refund.getCreatedAt()!=null&&refund.getCreatedAt().isBefore(cutoff))refund.eraseAccount();
    }
    private Summary summary(RefundRequest refund){return new Summary(refund.getOrder().getId(),refund.getOrder().getParticipant().getDisplayName(),refund.getStatus(),refund.isLatePayment(),refund.getRequestedAmount(),refund.getVerifiedReceivedAmount(),refund.getCreatedAt(),refund.getReceiptVerifiedAt(),refund.getReceiptVerifiedBy(),refund.getProcessedAt(),refund.getProcessedBy(),refund.getReason(),refund.getDecisionReason(),refund.isTransferAcknowledged());}
}
