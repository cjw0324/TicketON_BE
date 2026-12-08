package org.codenbug.user.domain.user.entity;

import java.time.LocalDateTime;

import org.codenbug.user.domain.user.constant.UserRole;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 회원. 구글 OIDC 계정(sub) 하나당 한 명 */
@Entity
@Table(name = "users")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class User {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "user_id")
	private Long userId;

	/** 구글 계정 고유 ID (ID 토큰의 sub). 이메일은 바뀔 수 있어 식별자로 쓰지 않는다 */
	@Column(name = "google_sub", nullable = false, unique = true)
	private String googleSub;

	@Column(name = "email", nullable = false)
	private String email;

	@Column(name = "name")
	private String name;

	@Column(name = "sex")
	private String sex;

	@Column(name = "phoneNum")
	private String phoneNum;

	@Column(name = "addresses")
	private String location;

	@Column(name = "age")
	private Integer age;

	@Column(name = "role", nullable = false)
	private String role;

	@CreationTimestamp
	@Column(name = "created_at", updatable = false)
	private LocalDateTime createdAt;

	@UpdateTimestamp
	@Column(name = "modified_at")
	private LocalDateTime modifiedAt;

	public static User fromGoogle(String googleSub, String email, String name) {
		return User.builder()
			.googleSub(googleSub)
			.email(email)
			.name(name)
			.role(UserRole.USER.getRole())
			.build();
	}

	public void update(String name, Integer age, String sex, String phoneNum, String location) {
		this.name = name;
		this.age = age;
		this.sex = sex;
		this.phoneNum = phoneNum;
		this.location = location;
	}

	public void updateRole(String role) {
		this.role = role;
	}

	public void changeEmail(String email) {
		this.email = email;
	}
}
