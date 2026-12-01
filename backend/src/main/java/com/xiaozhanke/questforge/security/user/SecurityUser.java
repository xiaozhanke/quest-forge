package com.xiaozhanke.questforge.security.user;

import lombok.Data;
import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.SpringSecurityCoreVersion;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.util.Assert;

import java.io.Serial;
import java.io.Serializable;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;

/**
 * Spring Security 核心用户对象
 *
 * @author xiaozhanke
 */
@Data
public class SecurityUser implements UserDetails, CredentialsContainer, Serializable {

    @Serial
    private static final long serialVersionUID = SpringSecurityCoreVersion.SERIAL_VERSION_UID;

    /**
     * 用户名
     */
    private final String username;
    /**
     * 用户昵称
     */
    private final String nickname;
    /**
     * 手机号码
     */
    private final String phone;
    /**
     * 电子邮箱
     */
    private final String email;
    /**
     * 权限集合
     */
    private final Set<GrantedAuthority> authorities;
    /**
     * 账户是否启用
     */
    private final boolean enabled;
    /**
     * 账户是否未锁定
     */
    private final boolean accountNonLocked;
    /**
     * 密码
     */
    private String password;

    /**
     * 构造默认启用且未锁定的用户对象（保持兼容）
     */
    public SecurityUser(String username, String password, String nickname, String phone, String email,
                        Collection<? extends GrantedAuthority> authorities) {
        this(username, password, nickname, phone, email, true, true, authorities);
    }

    /**
     * 完整用户构造器（显式包含启用与锁定状态）
     */
    public SecurityUser(String username, String password, String nickname, String phone, String email,
                        boolean enabled, boolean accountNonLocked,
                        Collection<? extends GrantedAuthority> authorities) {
        this.username = username;
        this.password = password;
        this.nickname = nickname;
        this.phone = phone;
        this.email = email;
        this.enabled = enabled;
        this.accountNonLocked = accountNonLocked;
        // 先排序再拷贝到 LinkedHashSet，确保迭代顺序稳定且避免序列化 TreeSet 私有 Comparator
        this.authorities = Collections.unmodifiableSet(new LinkedHashSet<>(sortAuthorities(authorities)));
    }

    private static SortedSet<GrantedAuthority> sortAuthorities(Collection<? extends GrantedAuthority> authorities) {
        Assert.notNull(authorities, "不能传入空的 GrantedAuthority 集合");
        SortedSet<GrantedAuthority> sortedAuthorities = new TreeSet<>(new AuthorityComparator());
        for (GrantedAuthority grantedAuthority : authorities) {
            Assert.notNull(grantedAuthority, "GrantedAuthority 列表中不能包含空元素");
            sortedAuthorities.add(grantedAuthority);
        }
        return sortedAuthorities;
    }

    @Override
    public void eraseCredentials() {
        this.password = null;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return this.authorities;
    }

    @Override
    public String getPassword() {
        return this.password;
    }

    @Override
    public String getUsername() {
        return this.username;
    }

    @Override
    public boolean isEnabled() {
        return this.enabled;
    }

    @Override
    public boolean isAccountNonLocked() {
        return this.accountNonLocked;
    }

    private static class AuthorityComparator implements Comparator<GrantedAuthority>, Serializable {

        @Serial
        private static final long serialVersionUID = SpringSecurityCoreVersion.SERIAL_VERSION_UID;

        @Override
        public int compare(GrantedAuthority g1, GrantedAuthority g2) {
            if (g2.getAuthority() == null) {
                return -1;
            }
            if (g1.getAuthority() == null) {
                return 1;
            }
            return g1.getAuthority().compareTo(g2.getAuthority());
        }

    }

}
