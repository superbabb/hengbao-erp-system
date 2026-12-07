package com.hengbao.system;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.hengbao.common.exception.ServiceException;
import com.hengbao.common.security.CurrentUser;
import com.hengbao.common.security.SessionService;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

/**
 * 校验登录凭据和账号状态，管理密码重试次数，并为会话加载角色与权限。
 * @author pigzhu
 */
@Service
public class AuthenticationService {
    private static final String RETRY_PREFIX = "hengbao:erp4:password-retries:";
    private static final RedisScript<Long> ADD_FAILURE = RedisScript.of("""
        local count = redis.call('INCR', KEYS[1])
        redis.call('PEXPIRE', KEYS[1], ARGV[1])
        return count
        """, Long.class);

    private final AccountMapper accounts;
    private final PasswordEncoder passwords;
    private final SessionService sessions;
    private final StringRedisTemplate redis;
    private final TransactionTemplate transactions;
    private final String fallbackHash;
    private final int retries;
    private final Duration lockTime;

    /**
     * 初始化认证依赖和密码重试设置。
     * @param accounts 账号查询及登录日志 Mapper
     * @param passwords 密码编码器
     * @param sessions 会话服务
     * @param redis 密码错误次数存储
     * @param transactions 更新登录信息和日志使用的事务模板
     * @param retries 触发锁定的错误次数
     * @param lockTime 重试计数有效期
     */
    public AuthenticationService(AccountMapper accounts, PasswordEncoder passwords, SessionService sessions,
                                 StringRedisTemplate redis, TransactionTemplate transactions,
                                 @Value("${erp.login.max-retries}") int retries,
                                 @Value("${erp.login.lock-time}") Duration lockTime) {
        this.accounts = accounts;
        this.passwords = passwords;
        this.sessions = sessions;
        this.redis = redis;
        this.transactions = transactions;
        this.retries = retries;
        this.lockTime = lockTime;
        this.fallbackHash = passwords.encode(UUID.randomUUID().toString());
    }

    /**
     * 校验登录参数、IP、账号状态与密码，记录结果并创建会话。
     * @param name 登录账号名
     * @param password 用户提交的密码
     * @param ip 客户端 IP
     * @return 已签发的会话 JWT
     * @throws ServiceException 登录参数、IP、账号状态、重试限制或密码校验不通过
     */
    public String login(String name, String password, String ip) {
        if (!StringUtils.hasText(name) || !StringUtils.hasLength(password)
                || name.length() > 30 || password.length() > 20) {
            throw new ServiceException("用户不存在或密码错误");
        }
        String blacklist = accounts.configValue("sys.login.blackIPList");
        if (StringUtils.hasText(blacklist) && Arrays.stream(blacklist.split(";"))
                .map(String::trim).anyMatch(entry -> matchesBlockedIp(entry, ip))) {
            throw failure(name, ip, "很遗憾，访问IP已被列入系统黑名单");
        }

        Account account = accounts.selectOne(Wrappers.<Account>lambdaQuery()
                .eq(Account::getUserName, name).eq(Account::getDelFlag, "0"));
        if (account == null) {
            passwords.matches(password, fallbackHash);
            throw failure(name, ip, "用户不存在或密码错误");
        }
        if (!"0".equals(account.getStatus())) {
            throw failure(name, ip, "账号已停用");
        }

        String retryKey = RETRY_PREFIX + account.getUserId();
        String failures = redis.opsForValue().get(retryKey);
        if (failures != null && Integer.parseInt(failures) >= retries) {
            throw failure(name, ip, "密码错误次数过多，请稍后重试");
        }
        if (!passwords.matches(password, account.getPassword())) {
            redis.execute(ADD_FAILURE, List.of(retryKey), Long.toString(lockTime.toMillis()));
            throw failure(name, ip, "用户不存在或密码错误");
        }

        transactions.executeWithoutResult(status -> {
            accounts.updateLogin(account.getUserId(), ip);
            accounts.recordLogin(account.getUserName(), "0", ip, "登录成功");
        });
        redis.delete(retryKey);
        return sessions.create(account.getUserId());
    }

    /**
     * 解析会话并加载有效账号的角色和权限。
     * @param authorization HTTP Authorization 请求头
     * @return 当前会话用户，会话或账号无效时为 null
     */
    public CurrentUser authenticate(String authorization) {
        SessionService.Session session = sessions.find(authorization);
        if (session == null) {
            return null;
        }
        Account account = accounts.selectById(session.userId());
        if (account == null || !"0".equals(account.getStatus()) || !"0".equals(account.getDelFlag())) {
            sessions.delete(session.id());
            return null;
        }
        account.setPassword(null);
        Set<String> roles = account.isAdmin() ? Set.of("admin") : split(accounts.roleKeys(account.getUserId()));
        Set<String> permissions = account.isAdmin() ? Set.of("*:*:*") : split(accounts.permissions(account.getUserId()));
        return new CurrentUser(account, roles, permissions, session.id());
    }

    /**
     * 按初始密码修改设置检查是否需要提示改密。
     * @param account 待检查的账号
     * @return 启用提示且账号没有密码更新时间时为 true
     */
    public boolean needsInitialPasswordChange(Account account) {
        return account.getPwdUpdateDate() == null
                && readInt("sys.account.initPasswordModify") == 1;
    }

    /**
     * 按系统配置的有效天数检查密码是否过期。
     * @param account 待检查的账号
     * @return 启用有效期且无更新时间或超出有效天数时为 true
     */
    public boolean isPasswordExpired(Account account) {
        int days = readInt("sys.account.passwordValidateDays");
        return days > 0 && (account.getPwdUpdateDate() == null || Duration.between(
                account.getPwdUpdateDate().toInstant(), Instant.now()).toDays() > days);
    }

    /**
     * 将客户端 IP 与黑名单规则匹配，支持 IPv4 通配段及地址或网段。
     * @param entry 单条 IP 黑名单规则
     * @param ip 客户端 IP
     * @return 规则匹配时为 true，无效规则为 false
     */
    private boolean matchesBlockedIp(String entry, String ip) {
        if (entry.isBlank()) {
            return false;
        }
        if (entry.indexOf('*') >= 0) {
            String[] rule = entry.split("\\.", -1);
            String[] parts = ip.split("\\.", -1);
            return rule.length == 4 && parts.length == 4
                    && java.util.stream.IntStream.range(0, 4)
                            .allMatch(index -> "*".equals(rule[index]) || rule[index].equals(parts[index]));
        }
        try {
            return new org.springframework.security.web.util.matcher.IpAddressMatcher(entry).matches(ip);
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    /**
     * 将系统配置值读取为整数。
     * @param key 系统配置键
     * @return 解析出的整数，缺失或格式错误时为 0
     */
    private int readInt(String key) {
        String value = accounts.configValue(key);
        try {
            return value == null ? 0 : Integer.parseInt(value.trim());
        } catch (NumberFormatException exception) {
            return 0;
        }
    }

    /**
     * 记录登录失败并构造业务异常。
     * @param name 登录账号名
     * @param ip 客户端 IP
     * @param message 失败原因
     * @return 携带失败提示的业务异常
     */
    private ServiceException failure(String name, String ip, String message) {
        accounts.recordLogin(name, "1", ip, message);
        return new ServiceException(message);
    }

    /**
     * 展开逗号分隔的角色或权限字符串，清理空项并去重。
     * @param values 数据库返回的角色或权限字符串列表
     * @return 去重后的标识集合
     */
    private Set<String> split(List<String> values) {
        Set<String> result = new LinkedHashSet<>();
        for (String value : values) {
            if (StringUtils.hasText(value)) {
                for (String entry : value.split(",")) {
                    if (StringUtils.hasText(entry)) {
                        result.add(entry.trim());
                    }
                }
            }
        }
        return result;
    }
}
