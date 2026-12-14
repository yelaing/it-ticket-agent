package com.library.agent.exception;

/** 触发 LLM 调用限流（令牌桶无令牌）。由全局异常处理转成 HTTP 429。 */
public class RateLimitExceededException extends RuntimeException {

    public RateLimitExceededException(String message) {
        super(message);
    }
}
