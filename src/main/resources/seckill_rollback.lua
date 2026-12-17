--- 秒杀补偿脚本：订单消息发送到 RabbitMQ 失败时，回补 Redis 预扣减的库存，
--- 并把用户从已下单集合中移除，使用户可以重新抢购。
--- 参数：ARGV[1] 秒杀券id  ARGV[2] 用户id

local voucherId = ARGV[1]
local userId = ARGV[2]

local stockKey = 'seckill:stock:' .. voucherId
local orderKey = 'seckill:order:' .. voucherId

-- 只有该用户确实在已下单集合中时才回补，避免重复补偿导致库存虚增
if (tonumber(redis.call('srem', orderKey, userId)) == 1) then
    redis.call('incrby', stockKey, 1)
    return 1
end
return 0
