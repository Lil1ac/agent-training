package com.agent.training.dify.model;

import com.agent.training.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import java.util.Base64;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;

class ModelCredentialCipherTest {
    @Test
    void encryptsWithFreshNonceAndRejectsSwappedOrDamagedCiphertext() {
        var cipher = new ModelCredentialCipher(Base64.getEncoder().encodeToString(new byte[32]));
        UUID id = UUID.randomUUID();
        String a = cipher.encrypt(id, "secret-key"), b = cipher.encrypt(id, "secret-key");
        assertThat(a).doesNotContain("secret-key").isNotEqualTo(b);
        assertThat(cipher.decrypt(id, a)).isEqualTo("secret-key");
        assertThatThrownBy(() -> cipher.decrypt(UUID.randomUUID(), a)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> cipher.decrypt(id, a.substring(0, a.length() - 8))).isInstanceOf(BusinessException.class);
        byte[] other = new byte[32]; other[0] = 1;
        var wrongKey = new ModelCredentialCipher(Base64.getEncoder().encodeToString(other));
        assertThatThrownBy(() -> wrongKey.decrypt(id, a)).isInstanceOf(BusinessException.class);
    }

    @Test
    void neverFallsBackToPlaintextOrADefaultKey() {
        var cipher = new ModelCredentialCipher("");
        assertThat(cipher.configured()).isFalse();
        assertThatThrownBy(() -> cipher.encrypt(UUID.randomUUID(), "key")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> new ModelCredentialCipher("invalid")).isInstanceOf(IllegalArgumentException.class);
    }
}
