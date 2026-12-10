// 阅读问答、检索和分析都会消耗模型额度。各入口把用户 ID 交给这里，让同一账号共享限额。
package io.github.jzcool666.videodesk.ai;

import io.github.jzcool666.videodesk.infrastructure.redis.RedisKeys;

import io.github.jzcool666.videodesk.common.ErrorCode;
import io.github.jzcool666.videodesk.exception.BusinessException;
import org.redisson.api.*;
import org.springframework.stereotype.Service;

/** Shared paid-call admission; no dependency on MQ, Agent or model execution. */
@Service
public class AiQuotaService {
  private final RedissonClient redis;

  public AiQuotaService(RedissonClient redis) {
    this.redis = redis;
  }

  public boolean tryAcquire(Long user) {
    RRateLimiter personal = redis.getRateLimiter(RedisKeys.key("limit:ai:user:") + user);
    personal.trySetRate(RateType.OVERALL, 5, 1, RateIntervalUnit.MINUTES);
    if (!personal.tryAcquire()) return false;
    RRateLimiter global = redis.getRateLimiter(RedisKeys.key("limit:ai:global"));
    global.trySetRate(RateType.OVERALL, 30, 1, RateIntervalUnit.MINUTES);
    return global.tryAcquire();
  }

  public void requireAiQuota(Long user) {
    try {
      if (!tryAcquire(user)) throw new BusinessException(ErrorCode.RATE_LIMITED, "AI 请求过于频繁，请稍后再试");
    } catch (BusinessException e) {
      throw e;
    } catch (RuntimeException e) {
      throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, "AI 服务限流器暂不可用，请稍后再试");
    }
  }
}
