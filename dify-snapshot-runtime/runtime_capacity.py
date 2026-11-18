"""进程内并发准入和观测；不把 HTTP 连接数当成执行槽位数。"""

import os
from threading import Lock


class RunCapacity:
    def __init__(self, limit: int):
        if limit < 1:
            raise ValueError('AGENT_TRAINING_ENGINE_MAX_CONCURRENT must be positive')
        self.limit = limit
        self.active = self.peak = self.accepted = self.rejected = 0
        self.lock = Lock()

    def acquire(self, blocking=False):
        if blocking:
            raise ValueError('Runtime admission must not block')
        with self.lock:
            if self.active >= self.limit:
                self.rejected += 1
                return False
            self.active += 1
            self.accepted += 1
            self.peak = max(self.peak, self.active)
            return True

    def release(self):
        with self.lock:
            if self.active <= 0:
                raise ValueError('Runtime slot released more than once')
            self.active -= 1

    def snapshot(self):
        with self.lock:
            return dict(pid=os.getpid(), limit=self.limit, active=self.active, peak=self.peak,
                        accepted=self.accepted, rejected=self.rejected)
