package com.agent.training.resource.archive;

/** 只接收服务端生成的不可变键，业务接口不接受外部 URL。 */
interface ObjectBucket {
    boolean enabled();
    void put(String key, byte[] bytes);
    byte[] read(String key, int size);
    void remove(String key);
}
