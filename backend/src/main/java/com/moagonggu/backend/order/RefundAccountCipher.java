package com.moagonggu.backend.order;

import java.util.*;
import java.io.*;
import java.security.SecureRandom;
import javax.crypto.Cipher;
import javax.crypto.spec.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@Component
public class RefundAccountCipher {
    public record Account(String bankName,String accountNumber,String accountHolder){
        @Override public String toString(){return "RefundAccount[REDACTED]";}
    }
    private final byte[] key;
    private final String keyId;
    private final SecureRandom random=new SecureRandom();
    public RefundAccountCipher(@Value("${refunds.enabled:false}") boolean enabled,
        @Value("${refunds.account-key-base64:}") String encoded,@Value("${refunds.account-key-id:}") String keyId){
        this.keyId=keyId;
        if(!enabled){key=null;return;}
        try{key=Base64.getDecoder().decode(encoded);if(key.length!=32||!keyId.matches("[a-zA-Z0-9_-]{1,80}"))throw new IllegalArgumentException();}
        catch(IllegalArgumentException invalid){throw new IllegalStateException("Refund encryption configuration is invalid");}
    }
    public boolean available(){return key!=null;}
    public String keyId(){return keyId;}
    private void requireConfigured(){if(!available())throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"환불 계좌 보안 설정이 준비되지 않았습니다. 계좌 정보를 입력하지 마세요.");}
    public String encrypt(UUID orderId,Account account){
        requireConfigured();
        try{
            var bytes=new ByteArrayOutputStream();var out=new DataOutputStream(bytes);out.writeUTF(account.bankName());out.writeUTF(account.accountNumber());out.writeUTF(account.accountHolder());
            byte[] nonce=new byte[12];random.nextBytes(nonce);
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,nonce));
            cipher.updateAAD(orderId.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            byte[] ciphertext=cipher.doFinal(bytes.toByteArray());var packed=new ByteArrayOutputStream();packed.write(nonce);packed.write(ciphertext);
            return Base64.getEncoder().encodeToString(packed.toByteArray());
        }catch(Exception failure){throw new IllegalStateException("Refund account encryption failed");}
    }
    public Account decrypt(UUID orderId,String storedKeyId,String value){
        if(value==null)return null;requireConfigured();
        if(!keyId.equals(storedKeyId))throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"환불 계좌 암호화 키를 확인해야 합니다.");
        try{
            byte[] packed=Base64.getDecoder().decode(value);if(packed.length<29)throw new IllegalArgumentException();
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,Arrays.copyOfRange(packed,0,12)));
            cipher.updateAAD(orderId.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            var in=new DataInputStream(new ByteArrayInputStream(cipher.doFinal(Arrays.copyOfRange(packed,12,packed.length))));
            var account=new Account(in.readUTF(),in.readUTF(),in.readUTF());if(in.available()!=0)throw new IllegalArgumentException();return account;
        }catch(Exception failure){throw new IllegalStateException("Refund account authentication failed");}
    }
}
