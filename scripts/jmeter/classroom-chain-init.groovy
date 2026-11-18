// setUp 与执行线程组共享本次测试的数据，重复运行同一个 JVM 时也不会读到上一轮账号。
props.put('classroom.students', new java.util.concurrent.ConcurrentHashMap<Integer, Map>())
props.put('classroom.samples', new java.util.concurrent.ConcurrentHashMap<Integer, Map>())
props.put('classroom.responses', new java.util.concurrent.ConcurrentHashMap<Integer, String>())
SampleResult.setSuccessful(true)
SampleResult.setResponseCodeOK()
