import 'package:flutter/material.dart';

import '../../models/auth_models.dart';
import '../../services/api_client.dart';
import '../../services/app_services.dart';
import '../../theme/obsidian_theme.dart';
import '../../widgets/obsidian_widgets.dart';

/// Mirror of Penpot `07 — Citizen Mobile` -> `Auth / Mobile / Login & Signup`.
///
/// Supports Login (all roles) and Signup (CITIZEN / OPERATOR only; ADMIN is
/// web-only from seed data).
class AuthScreen extends StatefulWidget {
  const AuthScreen({
    super.key,
    required this.services,
  });

  final AppServices services;

  @override
  State<AuthScreen> createState() => _AuthScreenState();
}

class _AuthScreenState extends State<AuthScreen> {
  final _formKey = GlobalKey<FormState>();
  final _nameController = TextEditingController();
  final _emailController = TextEditingController();
  final _phoneController = TextEditingController();
  final _passwordController = TextEditingController();

  bool _isSignup = false;
  UserRole _selectedRole = UserRole.citizen;
  bool _obscurePassword = true;
  bool _isSubmitting = false;
  String? _errorMessage;

  @override
  void dispose() {
    _nameController.dispose();
    _emailController.dispose();
    _phoneController.dispose();
    _passwordController.dispose();
    super.dispose();
  }

  Future<void> _submit() async {
    if (!(_formKey.currentState?.validate() ?? false)) return;

    setState(() {
      _isSubmitting = true;
      _errorMessage = null;
    });

    try {
      if (_isSignup) {
        await widget.services.authService.signup(
          SignupPayload(
            fullName: _nameController.text,
            email: _emailController.text,
            password: _passwordController.text,
            role: _selectedRole,
            phoneNumber: _phoneController.text,
          ),
        );
      } else {
        await widget.services.authService.login(
          LoginPayload(
            email: _emailController.text,
            password: _passwordController.text,
          ),
        );
      }
      // Root router in main.dart automatically routes by role via sessionNotifier.
    } on ApiException catch (e) {
      if (!mounted) return;
      setState(() => _errorMessage = e.message);
    } catch (_) {
      if (!mounted) return;
      setState(() {
        _errorMessage = 'Something went wrong. Please verify your connection.';
      });
    } finally {
      if (mounted) {
        setState(() => _isSubmitting = false);
      }
    }
  }

  void _switchMode(bool signup) {
    if (_isSignup == signup) return;
    setState(() {
      _isSignup = signup;
      _errorMessage = null;
    });
  }

  @override
  Widget build(BuildContext context) {
    final ctaLabel = _isSignup
        ? (_selectedRole == UserRole.citizen
            ? 'Create Citizen Account'
            : 'Create Operator Account')
        : 'Sign In';

    return Scaffold(
      backgroundColor: ObsidianColors.bgCanvas,
      body: SafeArea(
        child: SingleChildScrollView(
          padding: const EdgeInsets.symmetric(horizontal: 24, vertical: 20),
          child: Form(
            key: _formKey,
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                const SizedBox(height: 16),
                // Brand accent bar (Penpot: Auth / Brand Accent)
                Container(
                  width: 28,
                  height: 3,
                  color: ObsidianColors.incidentS5Marker,
                ),
                const SizedBox(height: 14),
                Text(
                  'Alexandria Dispatch',
                  style: ObsidianText.screenTitle().copyWith(fontSize: 22),
                ),
                const SizedBox(height: 6),
                Text(
                  'Rapid Response Mobile Network  •  Citizen & Operator',
                  style: ObsidianText.secondary(),
                ),
                const SizedBox(height: 24),

                // Segmented Toggle: Sign In | Create Account
                Container(
                  height: 44,
                  padding: const EdgeInsets.all(3),
                  decoration: BoxDecoration(
                    color: ObsidianColors.bgSurface,
                    borderRadius: BorderRadius.circular(ObsidianRadii.md),
                    border: Border.all(color: ObsidianColors.borderSubtle),
                  ),
                  child: Row(
                    children: [
                      _TabButton(
                        label: 'Sign In',
                        active: !_isSignup,
                        onTap: () => _switchMode(false),
                      ),
                      _TabButton(
                        label: 'Create Account',
                        active: _isSignup,
                        onTap: () => _switchMode(true),
                      ),
                    ],
                  ),
                ),

                const SizedBox(height: 24),

                if (_isSignup) ...[
                  Text('ACCOUNT ROLE', style: ObsidianText.section()),
                  const SizedBox(height: 10),
                  Row(
                    children: [
                      Expanded(
                        child: _RoleCard(
                          title: 'CITIZEN',
                          subtitle: 'Report & track help',
                          selected: _selectedRole == UserRole.citizen,
                          onTap: () =>
                              setState(() => _selectedRole = UserRole.citizen),
                        ),
                      ),
                      const SizedBox(width: 12),
                      Expanded(
                        child: _RoleCard(
                          title: 'OPERATOR',
                          subtitle: 'Field response unit',
                          selected: _selectedRole == UserRole.operator,
                          onTap: () =>
                              setState(() => _selectedRole = UserRole.operator),
                        ),
                      ),
                    ],
                  ),
                  const SizedBox(height: 20),

                  const _FieldLabel('FULL NAME'),
                  TextFormField(
                    controller: _nameController,
                    textCapitalization: TextCapitalization.words,
                    style: ObsidianText.body(),
                    decoration: const InputDecoration(
                      hintText: 'Youssef El-Masry',
                    ),
                    validator: (value) {
                      final trimmed = value?.trim() ?? '';
                      if (trimmed.isEmpty) return 'Full name is required';
                      if (trimmed.length > 100) return 'Max 100 characters';
                      return null;
                    },
                  ),
                  const SizedBox(height: 16),
                ],

                const _FieldLabel('EMAIL ADDRESS'),
                TextFormField(
                  controller: _emailController,
                  keyboardType: TextInputType.emailAddress,
                  autocorrect: false,
                  style: ObsidianText.body(),
                  decoration: const InputDecoration(
                    hintText: 'youssef.masry@alexu.edu.eg',
                  ),
                  validator: (value) {
                    final trimmed = value?.trim() ?? '';
                    if (trimmed.isEmpty) return 'Email is required';
                    if (!trimmed.contains('@') || !trimmed.contains('.')) {
                      return 'Enter a valid email address';
                    }
                    return null;
                  },
                ),
                const SizedBox(height: 16),

                if (_isSignup) ...[
                  _FieldLabel(
                    _selectedRole == UserRole.citizen
                        ? 'PHONE NUMBER (REQUIRED FOR CITIZEN)'
                        : 'PHONE NUMBER (OPTIONAL)',
                  ),
                  TextFormField(
                    controller: _phoneController,
                    keyboardType: TextInputType.phone,
                    style: ObsidianText.coordinate(),
                    decoration: const InputDecoration(
                      hintText: '+20 100 555 0194',
                    ),
                    validator: (value) {
                      final trimmed = value?.trim() ?? '';
                      if (_selectedRole == UserRole.citizen && trimmed.isEmpty) {
                        return 'Phone number is required for citizens';
                      }
                      return null;
                    },
                  ),
                  const SizedBox(height: 16),
                ],

                _FieldLabel(
                  _isSignup ? 'PASSWORD (MIN 6 CHARS)' : 'PASSWORD',
                ),
                TextFormField(
                  controller: _passwordController,
                  obscureText: _obscurePassword,
                  style: ObsidianText.body(),
                  decoration: InputDecoration(
                    hintText: '••••••••',
                    suffixIcon: IconButton(
                      onPressed: () => setState(
                        () => _obscurePassword = !_obscurePassword,
                      ),
                      icon: Icon(
                        _obscurePassword
                            ? Icons.visibility_off_outlined
                            : Icons.visibility_outlined,
                        color: ObsidianColors.inkMuted,
                        size: 18,
                      ),
                    ),
                  ),
                  validator: (value) {
                    final text = value ?? '';
                    if (text.isEmpty) return 'Password is required';
                    if (_isSignup && text.length < 6) {
                      return 'Password must be at least 6 characters';
                    }
                    return null;
                  },
                ),

                if (_errorMessage != null) ...[
                  const SizedBox(height: 16),
                  Container(
                    width: double.infinity,
                    padding: const EdgeInsets.all(12),
                    decoration: BoxDecoration(
                      color: ObsidianColors.incidentS5Fill.withValues(alpha: 0.18),
                      borderRadius: BorderRadius.circular(ObsidianRadii.md),
                      border: Border.all(
                        color: ObsidianColors.incidentS5Marker,
                      ),
                    ),
                    child: Text(
                      _errorMessage!,
                      style: ObsidianText.secondary(
                        color: ObsidianColors.inkPrimary,
                      ),
                    ),
                  ),
                ],

                const SizedBox(height: 24),
                ObsidianPrimaryButton(
                  label: ctaLabel,
                  isLoading: _isSubmitting,
                  onPressed: _submit,
                ),

                const SizedBox(height: 28),
                const Divider(color: ObsidianColors.borderSubtle, height: 1),
                const SizedBox(height: 16),
                Text(
                  'Admin spectator accounts are pre-provisioned.\n'
                  'Use Sign In on desktop to open the City Map.',
                  style: ObsidianText.secondary(color: ObsidianColors.inkMuted),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

class _TabButton extends StatelessWidget {
  const _TabButton({
    required this.label,
    required this.active,
    required this.onTap,
  });

  final String label;
  final bool active;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return Expanded(
      child: Material(
        color: active ? ObsidianColors.bgElevated : Colors.transparent,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(ObsidianRadii.sm),
          side: active
              ? const BorderSide(color: ObsidianColors.borderStrong)
              : BorderSide.none,
        ),
        child: InkWell(
          onTap: onTap,
          borderRadius: BorderRadius.circular(ObsidianRadii.sm),
          child: Center(
            child: Text(
              label,
              style: ObsidianText.secondary(
                color: active
                    ? ObsidianColors.inkPrimary
                    : ObsidianColors.inkSecondary,
              ).copyWith(
                fontWeight: active ? FontWeight.w600 : FontWeight.w500,
              ),
            ),
          ),
        ),
      ),
    );
  }
}

class _RoleCard extends StatelessWidget {
  const _RoleCard({
    required this.title,
    required this.subtitle,
    required this.selected,
    required this.onTap,
  });

  final String title;
  final String subtitle;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return Material(
      color: ObsidianColors.bgSurface,
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(ObsidianRadii.md),
        side: BorderSide(
          color: selected
              ? ObsidianColors.inkPrimary
              : ObsidianColors.borderSubtle,
          width: selected ? 1.4 : 1,
        ),
      ),
      child: InkWell(
        onTap: onTap,
        borderRadius: BorderRadius.circular(ObsidianRadii.md),
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 14),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                title,
                style: ObsidianText.monoButton(
                  color: selected
                      ? ObsidianColors.inkPrimary
                      : ObsidianColors.inkSecondary,
                ),
              ),
              const SizedBox(height: 4),
              Text(
                subtitle,
                style: ObsidianText.secondary(
                  color: selected
                      ? ObsidianColors.inkSecondary
                      : ObsidianColors.inkMuted,
                ).copyWith(fontSize: 11),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _FieldLabel extends StatelessWidget {
  const _FieldLabel(this.text);

  final String text;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.only(bottom: 7),
      child: Text(text, style: ObsidianText.section()),
    );
  }
}
