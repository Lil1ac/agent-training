package com.agent.training.dify.model;

import com.agent.training.common.exception.BusinessException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;

/** 平台密钥独立于 JWT、Dify 令牌；AAD 防止不同凭据之间交换密文。 */
@Component
public class ModelCredentialCipher {
    private final byte[] key;
    private final SecureRandom random = new SecureRandom();

    public ModelCredentialCipher(@Value("${models.encryption-key:}") String encodedKey) {
        if (encodedKey.isBlank()) {
            key = null;
            return;
        }
        try {
            key = Base64.getDecoder().decode(encodedKey);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("MODEL_CREDENTIAL_ENCRYPTION_KEY 必须为 Base64 编码的 32 字节密钥");
        }
        if (key.length != 32) throw new IllegalArgumentException("MODEL_CREDENTIAL_ENCRYPTION_KEY 必须为 32 字节");
    }

    public boolean configured() { return key != null; }

    public String encrypt(UUID id, String plain) {
        requireKey();
        byte[] nonce = new byte[12];
        random.nextBytes(nonce);
        try {
            byte[] encrypted = cipher(Cipher.ENCRYPT_MODE, id, nonce).doFinal(plain.getBytes(StandardCharsets.UTF_8));
            return "v1:" + Base64.getEncoder().encodeToString(ByteBuffer.allocate(nonce.length + encrypted.length)
                    .put(nonce).put(encrypted).array());
        } catch (GeneralSecurityException ex) {
            throw new BusinessException("credential_encryption_failed", "无法加密模型凭据");
        }
    }

    public String decrypt(UUID id, String encoded) {
        requireKey();
        try {
            if (!encoded.startsWith("v1:")) throw new IllegalArgumentException();
            var bytes = ByteBuffer.wrap(Base64.getDecoder().decode(encoded.substring(3)));
            byte[] nonce = new byte[12];
            bytes.get(nonce);
            byte[] encrypted = new byte[bytes.remaining()];
            bytes.get(encrypted);
            return new String(cipher(Cipher.DECRYPT_MODE, id, nonce).doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | RuntimeException ex) {
            // 不向日志、调用者传播原密文或密码库异常。
            throw new BusinessException("credential_decryption_failed", "无法解密模型凭据，请检查平台加密密钥");
        }
    }

    private Cipher cipher(int mode, UUID id, byte[] nonce) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        cipher.updateAAD(("platform-model-credential:v1:" + id).getBytes(StandardCharsets.UTF_8));
        return cipher;
    }

    private void requireKey() {
        if (!configured()) throw new BusinessException("credential_key_missing", "请先配置平台模型凭据加密密钥");
    }
}
