package com.hmdp.service.impl;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.dto.Result;
import com.hmdp.dto.UserDTO;
import com.hmdp.entity.SeckillVoucher;
import com.hmdp.entity.VoucherOrder;
import com.hmdp.mapper.VoucherOrderMapper;
import com.hmdp.mq.SeckillOrderProducer;
import com.hmdp.service.ISeckillVoucherService;
import com.hmdp.service.IVoucherOrderService;
import com.hmdp.utils.RedisIdWorker;
import com.hmdp.utils.UserHolder;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.Resource;
import java.util.Collections;

/**
 * <p>
 * 服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Service
@Slf4j
public class VoucherOrderServiceImpl extends ServiceImpl<VoucherOrderMapper, VoucherOrder> implements IVoucherOrderService {
    @Resource
    private ISeckillVoucherService seckillVoucherService;
    @Resource
    private RedisIdWorker redisIdWorker;
    @Resource
    private RedissonClient redissonClient;
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource
    private SeckillOrderProducer seckillOrderProducer;
    /**
     * 自己注入自己为了获取代理对象 @Lazy 延迟注入 避免形成循环依赖
     */
    @Resource
    @Lazy
    private IVoucherOrderService voucherOrderService;

    /** 秒杀脚本：原子完成库存校验、一人一单校验（Redis 集合）、预扣库存 */
    private static final DefaultRedisScript<Long> SECKILL_SCRIPT;
    /** 补偿脚本：订单消息发送失败时回补库存、移除已下单记录 */
    private static final DefaultRedisScript<Long> SECKILL_ROLLBACK_SCRIPT;

    static {
        SECKILL_SCRIPT = new DefaultRedisScript<>();
        SECKILL_SCRIPT.setLocation(new ClassPathResource("seckill.lua"));
        SECKILL_SCRIPT.setResultType(Long.class);

        SECKILL_ROLLBACK_SCRIPT = new DefaultRedisScript<>();
        SECKILL_ROLLBACK_SCRIPT.setLocation(new ClassPathResource("seckill_rollback.lua"));
        SECKILL_ROLLBACK_SCRIPT.setResultType(Long.class);
    }

    /**
     * 秒杀优惠券（现行方案）
     * 1. Lua 脚本在 Redis 中原子完成：库存校验 + 一人一单校验（seckill:order:{voucherId} 集合）+ 预扣库存；
     * 2. Lua 返回成功后，由 Java 端把订单消息同步发送到 RabbitMQ（等待 publisher confirm）；
     * 3. 发送失败则执行补偿脚本回滚 Redis，并向前端返回失败；
     * 4. 消费者从 RabbitMQ 取出订单异步入库，数据库 (user_id, voucher_id) 唯一索引兜底一人一单。
     *
     * @param voucherId 券id
     * @return {@link Result}
     */
    @Override
    public Result seckillVoucher(Long voucherId) {
        //获取用户
        UserDTO user = UserHolder.getUser();
        //获取订单id
        Long orderId = redisIdWorker.nextId("order");
        //执行lua脚本
        Long res = stringRedisTemplate.execute(
                SECKILL_SCRIPT
                , Collections.emptyList()
                , voucherId.toString()
                , user.getId().toString());
        //判断结果是否为0
        int r = res == null ? -1 : res.intValue();
        if (r != 0) {
            //不为0 没有购买资格
            return Result.fail(r == 1 ? "库存不足" : "禁止重复下单");
        }
        //有购买资格，把订单消息发送到 RabbitMQ
        VoucherOrder voucherOrder = new VoucherOrder();
        voucherOrder.setId(orderId);
        voucherOrder.setUserId(user.getId());
        voucherOrder.setVoucherId(voucherId);
        try {
            seckillOrderProducer.sendOrder(voucherOrder);
        } catch (Exception e) {
            //发送失败：补偿回滚 Redis 中预扣的库存和已下单记录
            log.error("订单消息发送到 RabbitMQ 失败，开始补偿 Redis，orderId={}, userId={}, voucherId={}",
                    orderId, user.getId(), voucherId, e);
            rollbackRedis(voucherId, user.getId());
            return Result.fail("下单失败，请稍后重试");
        }
        return Result.ok(orderId);
    }

    /**
     * 补偿：回补 Redis 库存，并把用户从已下单集合中移除
     */
    private void rollbackRedis(Long voucherId, Long userId) {
        try {
            stringRedisTemplate.execute(SECKILL_ROLLBACK_SCRIPT, Collections.emptyList(),
                    voucherId.toString(), userId.toString());
        } catch (Exception ex) {
            log.error("【告警】Redis 补偿失败，需要人工核对库存，userId={}, voucherId={}", userId, voucherId, ex);
        }
    }

    /**
     * RabbitMQ 消费者调用：加 Redisson 锁后通过代理对象调用 createVoucherOrder，保证事务生效
     */
    @Override
    public void handleVoucherOrder(VoucherOrder voucherOrder) {
        Long userId = voucherOrder.getUserId();
        //创建锁对象（兜底）
        RLock lock = redissonClient.getLock("lock:order:" + userId);
        //获取锁
        boolean isLock = lock.tryLock();
        //判断是否获取锁成功
        if (!isLock) {
            //获取失败，抛出异常让消息重试
            throw new RuntimeException("获取订单锁失败，稍后重试");
        }
        try {
            voucherOrderService.createVoucherOrder(voucherOrder);
        } catch (DuplicateOrderException e) {
            //事务已回滚；重复订单属于正常的幂等场景，直接确认消息，不再重试
        } finally {
            //释放锁
            lock.unlock();
        }
    }

    /**
     * 订单入库（消费者异步执行）
     * 幂等保证：
     * - 同一订单 id 已存在（消息重复投递）：直接跳过；
     * - 同一用户对同一张券已有订单（唯一索引 uk_user_voucher 冲突）：记录告警并跳过，不抛异常，避免消息反复重试进入死信。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void createVoucherOrder(VoucherOrder voucherOrder) {
        Long userId = voucherOrder.getUserId();
        Long voucherId = voucherOrder.getVoucherId();
        //幂等：消息重复投递时，订单已入库则直接返回
        if (getById(voucherOrder.getId()) != null) {
            log.warn("订单已存在，忽略重复消息，orderId={}", voucherOrder.getId());
            return;
        }
        //扣减库存（乐观：stock > 0 才扣）
        boolean isSuccess = seckillVoucherService.update(
                new LambdaUpdateWrapper<SeckillVoucher>()
                        .eq(SeckillVoucher::getVoucherId, voucherId)
                        .gt(SeckillVoucher::getStock, 0)
                        .setSql("stock=stock-1"));
        if (!isSuccess) {
            log.error("【告警】数据库库存不足，订单未创建，orderId={}, userId={}, voucherId={}",
                    voucherOrder.getId(), userId, voucherId);
            //抛出异常：重试耗尽后消息进入死信队列，由人工处理
            throw new IllegalStateException("数据库库存不足，voucherId=" + voucherId);
        }
        //创建订单
        try {
            this.save(voucherOrder);
        } catch (DuplicateKeyException e) {
            //唯一索引 uk_user_voucher 兜底：该用户已有这张券的订单，回滚本次扣减的库存
            log.warn("【一人一单兜底】用户已有该优惠券订单，忽略重复下单，orderId={}, userId={}, voucherId={}",
                    voucherOrder.getId(), userId, voucherId);
            throw new DuplicateOrderException(e);
        }
    }

    /**
     * 内部异常：用于触发事务回滚，同时告诉外层“这是重复订单，不需要重试”
     */
    private static class DuplicateOrderException extends RuntimeException {
        DuplicateOrderException(Throwable cause) {
            super(cause);
        }
    }

    /* =====================================================================================
     * 以下为旧版实现，仅作对照保留，均已注释，不生效。
     * 现行一人一单方案：seckill.lua 中用 Redis 集合 sismember/sadd 判断用户是否已下单，
     * 数据库 tb_voucher_order 的唯一索引 uk_user_voucher(user_id, voucher_id) 兜底。
     * ===================================================================================== */

    /**
     * 旧版：基于 JVM 阻塞队列的异步下单（单机内存队列，重启丢消息，已被 RabbitMQ 方案取代）
     */
//    private static final BlockingQueue<VoucherOrder> orderTasks=new ArrayBlockingQueue<>(1024*1024);
    /*@Override
    public Result seckillVoucher(Long voucherId) {
        //获取用户
        UserDTO user = UserHolder.getUser();
        //执行lua脚本
        Long res = stringRedisTemplate.execute(
                SECKILL_SCRIPT
                , Collections.emptyList()
                , voucherId.toString()
                ,user.getId().toString());
        //判断结果是否为0
        int r=res.intValue();
        if (r!=0){
            //不为0 没有购买资格
            return Result.fail(r==1?"库存不足":"禁止重复下单");
        }
        //为0有购买资格
        Long orderId = redisIdWorker.nextId("order");
        //创建订单
        VoucherOrder voucherOrder = new VoucherOrder();
        voucherOrder.setVoucherId(voucherId);
        voucherOrder.setUserId(UserHolder.getUser().getId());
        voucherOrder.setId(orderId);
        //存入阻塞队列
        orderTasks.add(voucherOrder);
        //返回订单id
        return Result.ok(orderId);
    }*/

    /**
     * 旧版：基于 Redisson 分布式锁 + 查询数据库历史订单的一人一单（已被 Lua + Redis 集合方案取代）
     */
    /*@Override
    public Result seckillVoucher(Long voucherId) {
        //查询优惠券
        SeckillVoucher voucher = seckillVoucherService.getById(voucherId);
        //判断秒杀是否开始
        if (voucher.getBeginTime().isAfter(LocalDateTime.now())) {
            //秒杀尚未开始
            return Result.fail("秒杀尚未开始");
        }
        if (voucher.getEndTime().isBefore(LocalDateTime.now())) {
            //秒杀已经结束
            return Result.fail("秒杀已经结束");
        }
        //判断库存是否充足
        if (voucher.getStock() < 1) {
            //库存不足
            return Result.fail("库存不足");
        }
        Long userId = UserHolder.getUser().getId();
        //仅限单体应用使用
//        synchronized (userId.toString().intern()) {
//            IVoucherOrderService proxy = (IVoucherOrderService) AopContext.currentProxy();
//            return voucherOrderService.getResult(voucherId);
//        }
        //创建锁对象
//        SimpleRedisLock simpleRedisLock = new SimpleRedisLock("order:" + userId, stringRedisTemplate);
        RLock lock = redissonClient.getLock("lock:order:" + userId);
        //获取锁
//        boolean isLock = simpleRedisLock.tryLock(1200L);
        boolean isLock = lock.tryLock();
        //判断是否获取锁成功
        if (!isLock){
            //获取失败,返回错误或者重试
            return Result.fail("一人一单哦！");
        }
        try {
            return voucherOrderService.getResult(voucherId);
        } finally {
            //释放锁
            lock.unlock();
        }
    }*/

    /** 旧版分布式锁方案中的下单逻辑（查询数据库历史订单），已被注释的旧版 seckillVoucher 调用 */
    @Override
    @NotNull
    @Transactional(rollbackFor = Exception.class)
    public Result getResult(Long voucherId) {
        //是否下单
        Long userId = UserHolder.getUser().getId();
        Long count = lambdaQuery()
                .eq(VoucherOrder::getVoucherId, voucherId)
                .eq(VoucherOrder::getUserId, userId)
                .count();
        if (count > 0) {
            return Result.fail("禁止重复购买");
        }
        //扣减库存
        boolean isSuccess = seckillVoucherService.update(
                new LambdaUpdateWrapper<SeckillVoucher>()
                        .eq(SeckillVoucher::getVoucherId, voucherId)
                        .gt(SeckillVoucher::getStock, 0)
                        .setSql("stock=stock-1"));
        if (!isSuccess) {
            //库存不足
            return Result.fail("库存不足");
        }
        //创建订单
        VoucherOrder voucherOrder = new VoucherOrder();
        Long orderId = redisIdWorker.nextId("order");
        voucherOrder.setVoucherId(voucherId);
        voucherOrder.setUserId(UserHolder.getUser().getId());
        voucherOrder.setId(orderId);
        this.save(voucherOrder);
        //返回订单id
        return Result.ok(orderId);
    }
}
