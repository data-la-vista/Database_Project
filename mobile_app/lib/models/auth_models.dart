enum UserRole {
  citizen('CITIZEN'),
  operator('OPERATOR'),
  admin('ADMIN');

  const UserRole(this.wireValue);
  final String wireValue;

  static UserRole fromWire(String? value) {
    switch ((value ?? '').toUpperCase()) {
      case 'OPERATOR':
        return UserRole.operator;
      case 'ADMIN':
        return UserRole.admin;
      case 'CITIZEN':
      default:
        return UserRole.citizen;
    }
  }
}

class UserSummary {
  const UserSummary({
    required this.id,
    required this.fullName,
    required this.email,
    required this.role,
  });

  final int id;
  final String fullName;
  final String email;
  final UserRole role;

  factory UserSummary.fromJson(Map<String, dynamic> json) {
    return UserSummary(
      id: (json['id'] as num).toInt(),
      fullName: (json['fullName'] as String?) ?? '',
      email: (json['email'] as String?) ?? '',
      role: UserRole.fromWire(json['role'] as String?),
    );
  }

  Map<String, dynamic> toJson() => {
        'id': id,
        'fullName': fullName,
        'email': email,
        'role': role.wireValue,
      };
}

class AuthSession {
  const AuthSession({
    required this.token,
    required this.user,
    this.tokenType = 'Bearer',
    this.expiresInMs,
  });

  final String token;
  final String tokenType;
  final int? expiresInMs;
  final UserSummary user;

  factory AuthSession.fromJson(Map<String, dynamic> json) {
    return AuthSession(
      token: json['token'] as String,
      tokenType: (json['tokenType'] as String?) ?? 'Bearer',
      expiresInMs: (json['expiresInMs'] as num?)?.toInt(),
      user: UserSummary.fromJson(json['user'] as Map<String, dynamic>),
    );
  }
}

class SignupPayload {
  const SignupPayload({
    required this.fullName,
    required this.email,
    required this.password,
    required this.role,
    this.phoneNumber,
  });

  final String fullName;
  final String email;
  final String password;
  final UserRole role;
  final String? phoneNumber;

  Map<String, dynamic> toJson() => {
        'fullName': fullName.trim(),
        'email': email.trim(),
        'password': password,
        'role': role.wireValue,
        if (phoneNumber != null && phoneNumber!.trim().isNotEmpty)
          'phoneNumber': phoneNumber!.trim(),
      };
}

class LoginPayload {
  const LoginPayload({
    required this.email,
    required this.password,
  });

  final String email;
  final String password;

  Map<String, dynamic> toJson() => {
        'email': email.trim(),
        'password': password,
      };
}
