package com.agent.training.resource.archive;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ObjectTransferTest {
    private final ObjectBucket bucket = mock(ObjectBucket.class);
    private final byte[] data = {1, 2, 3};
    private final UUID id = UUID.randomUUID();

    @Test void verifiesRemoteBytesBeforeSwitchingTheSourceOfTruth() {
        var transfer = new ObjectTransfer(bucket);
        String sum = ObjectTransfer.digest(data);
        String key = "knowledge/" + id + "/" + sum;
        when(bucket.read(key, 3)).thenReturn(new byte[]{1, 2, 4}, data);
        assertThatThrownBy(() -> transfer.copy("knowledge", id, sum, data)).isInstanceOf(IllegalStateException.class);
        assertThat(transfer.copy("knowledge", id, sum, data)).isEqualTo(key);
        verify(bucket, times(2)).put(key, data);
        assertThatThrownBy(() -> transfer.load(key, 4, sum)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> transfer.copy("knowledge", id, sum, new byte[]{0})).isInstanceOf(IllegalStateException.class);
        verifyNoMoreInteractionsExceptReads();
    }

    private void verifyNoMoreInteractionsExceptReads() {
        verify(bucket, times(2)).put(any(), any());
        verify(bucket, never()).remove(any());
    }

    @Test void requiresExplicitStorageAndNeverFallsBackToAmbientCredentials() {
        assertThatThrownBy(() -> new StorageConfiguration().bucket("http://example.com", "files", "a", "b", "us-east-1", false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new StorageConfiguration().bucket("", "files", "a", "", "us-east-1", false))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
