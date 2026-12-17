-- 已有 hmdp 数据库的增量脚本：给优惠券订单表加 (user_id, voucher_id) 唯一索引，作为一人一单的数据库兜底
-- 执行前请先确认没有重复数据：
--   SELECT user_id, voucher_id, COUNT(*) c FROM tb_voucher_order GROUP BY user_id, voucher_id HAVING c > 1;
USE `hmdp`;
ALTER TABLE `tb_voucher_order`
  ADD UNIQUE KEY `uk_user_voucher` (`user_id`, `voucher_id`) USING BTREE;
