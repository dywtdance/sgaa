package org.sgaa.wechat.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Getter;
import lombok.Setter;

/**
 * 微信公众号参数（表 wechat_config，V4 新增，手工维护）。只有 id = 1 一行。
 *
 * <p>三个 *Enc 字段是 common.crypto.SecretCipher 的密文，不要直接输出；用 @Getter/@Setter 而不是 @Data（lombok.config）。
 */
@Getter
@Setter
@TableName("wechat_config")
public class WechatConfig {

    public static final long SINGLETON_ID = 1L;

    @TableId(type = IdType.INPUT)
    private Long id;

    private String appId;

    private String appSecretEnc;

    private String tokenEnc;

    private String aesKeyEnc;

    /** plain / safe */
    private String encryptMode;

    /** JSON：{"模板编码": "微信模板 ID"} */
    private String templateIds;

    @TableField(fill = FieldFill.INSERT)
    private Long createUser;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updateUser;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
