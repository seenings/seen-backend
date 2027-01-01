-- 分库专用 V1 基线：由 seen_service 现行结构导出，全部 IF NOT EXISTS，幂等（池老师出品）

CREATE TABLE IF NOT EXISTS `sms_code` (
  `id` int NOT NULL AUTO_INCREMENT COMMENT '自增ID',
  `phone` varchar(20) NOT NULL COMMENT '手机号码',
  `sms_id` int NOT NULL COMMENT '短信验证码id',
  `sms_code` int NOT NULL COMMENT '短信验证码',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_user` int NOT NULL DEFAULT '8888',
  `expire_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '验证码过期时间（UTC）',
  `used` tinyint NOT NULL DEFAULT '0' COMMENT '是否已使用：0=未使用，1=已使用',
  `attempts` int NOT NULL DEFAULT '0' COMMENT '校验失败次数，达到上限后作废',
  PRIMARY KEY (`id`),
  UNIQUE KEY `sms_code_pk_2` (`phone`,`sms_id`,`sms_code`),
  KEY `idx_sms_code_phone_update_time` (`phone`,`update_time`)
) ENGINE=InnoDB AUTO_INCREMENT=38 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='短信验证码列表';

CREATE TABLE IF NOT EXISTS `user_agreement_consent` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '自增ID',
  `user_id` bigint NOT NULL COMMENT '用户ID',
  `agreement_code` varchar(64) NOT NULL COMMENT '协议编码，如 chat-interpret-privacy',
  `agreement_version` varchar(32) NOT NULL COMMENT '协议版本号，如 1.0',
  `agreed` tinyint(1) NOT NULL DEFAULT '1' COMMENT '是否同意：1=同意，0=撤回/不同意',
  `valid_from` datetime NOT NULL COMMENT '生效时间（时态区间起点）',
  `valid_to` datetime DEFAULT NULL COMMENT '失效时间（时态区间终点，NULL 表示当前生效）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_user_agreement_consent_user_code_valid` (`user_id`,`agreement_code`,`valid_to`)
) ENGINE=InnoDB AUTO_INCREMENT=3 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户协议同意记录（时态存储，支持时间回溯）';

CREATE TABLE IF NOT EXISTS `email_code` (
  `id` int NOT NULL AUTO_INCREMENT COMMENT '自增ID',
  `email` varchar(128) NOT NULL COMMENT '邮箱',
  `code_id` int NOT NULL COMMENT '邮箱验证码id',
  `code` int NOT NULL COMMENT '邮箱验证码',
  `expire_time` datetime NOT NULL COMMENT '验证码过期时间（UTC）',
  `used` tinyint NOT NULL DEFAULT '0' COMMENT '是否已使用：0=未使用，1=已使用',
  `attempts` int NOT NULL DEFAULT '0' COMMENT '校验失败次数，达到上限后作废',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '发送/更新时间',
  `update_user` int NOT NULL DEFAULT '8888' COMMENT '更新用户',
  PRIMARY KEY (`id`),
  KEY `idx_email_code_email_update_time` (`email`,`update_time`)
) ENGINE=InnoDB AUTO_INCREMENT=2 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='邮箱验证码表';

CREATE TABLE IF NOT EXISTS `company_name` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '自增ID',
  `company_name` varchar(100) NOT NULL COMMENT '公司名称（去首尾空白归一化）',
  `source` varchar(16) NOT NULL DEFAULT 'USER' COMMENT '来源：HOT=每周热搜榜，USER=用户输入',
  `score` int NOT NULL DEFAULT '0' COMMENT '热搜权重分数，越大越靠前',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '更新时间（UTC）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_company_name_company_name` (`company_name`),
  KEY `idx_company_name_source` (`source`),
  KEY `idx_company_name_score` (`score`)
) ENGINE=InnoDB AUTO_INCREMENT=192 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='公司名称词库（热搜榜与用户输入）';
