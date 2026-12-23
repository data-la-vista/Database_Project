import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import 'models/auth_models.dart';
import 'screens/auth/auth_screen.dart';
import 'screens/citizen/report_emergency_screen.dart';
import 'screens/operator/operator_placeholder_screen.dart';
import 'services/app_services.dart';
import 'theme/obsidian_theme.dart';
import 'widgets/obsidian_widgets.dart';

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  SystemChrome.setSystemUIOverlayStyle(
    const SystemUiOverlayStyle(
      statusBarColor: Colors.transparent,
      statusBarIconBrightness: Brightness.light,
      systemNavigationBarColor: ObsidianColors.bgCanvas,
      systemNavigationBarIconBrightness: Brightness.light,
    ),
  );
  runApp(const DispatchApp());
}

class DispatchApp extends StatefulWidget {
  const DispatchApp({super.key});

  @override
  State<DispatchApp> createState() => _DispatchAppState();
}

class _DispatchAppState extends State<DispatchApp> {
  late final AppServices _services;
  final GlobalKey<NavigatorState> _navigatorKey = GlobalKey<NavigatorState>();
  bool _isBootstrapping = true;

  @override
  void initState() {
    super.initState();
    _services = AppServices.create();
    _services.authService.sessionNotifier.addListener(_onSessionChanged);
    _restoreSession();
  }

  // Sign-out (manual or HTTP 401) must also close screens pushed above home.
  void _onSessionChanged() {
    if (_services.authService.currentSession == null) {
      _navigatorKey.currentState?.popUntil((route) => route.isFirst);
    }
  }

  Future<void> _restoreSession() async {
    await _services.authService.restoreSession();
    if (!mounted) return;
    setState(() => _isBootstrapping = false);
  }

  @override
  void dispose() {
    _services.authService.sessionNotifier.removeListener(_onSessionChanged);
    _services.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      navigatorKey: _navigatorKey,
      title: 'Alexandria Dispatch',
      debugShowCheckedModeBanner: false,
      theme: buildObsidianTheme(),
      home: _isBootstrapping
          ? const _BootSplash()
          : ValueListenableBuilder<AuthSession?>(
        valueListenable: _services.authService.sessionNotifier,
        builder: (context, session, _) {
          if (session == null) {
            return AuthScreen(services: _services);
          }

          switch (session.user.role) {
            case UserRole.citizen:
              return ReportEmergencyScreen(services: _services);
            case UserRole.operator:
              return OperatorPlaceholderScreen(
                services: _services,
                user: session.user,
              );
            case UserRole.admin:
              return _AdminWebOnlyNotice(
                email: session.user.email,
                onSignOut: () => _services.authService.logout(),
              );
          }
        },
      ),
    );
  }
}

class _BootSplash extends StatelessWidget {
  const _BootSplash();

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: ObsidianColors.bgCanvas,
      body: Center(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Container(
              width: 32,
              height: 3,
              color: ObsidianColors.incidentS5Marker,
            ),
            const SizedBox(height: 16),
            Text(
              'Alexandria Dispatch',
              style: ObsidianText.screenTitle(),
            ),
            const SizedBox(height: 20),
            const SizedBox(
              width: 20,
              height: 20,
              child: CircularProgressIndicator(
                strokeWidth: 2,
                color: ObsidianColors.inkSecondary,
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _AdminWebOnlyNotice extends StatelessWidget {
  const _AdminWebOnlyNotice({
    required this.email,
    required this.onSignOut,
  });

  final String email;
  final VoidCallback onSignOut;

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: ObsidianColors.bgCanvas,
      body: SafeArea(
        child: Padding(
          padding: const EdgeInsets.all(24),
          child: Column(
            mainAxisAlignment: MainAxisAlignment.center,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Container(
                width: 28,
                height: 3,
                color: ObsidianColors.operatorStale,
              ),
              const SizedBox(height: 14),
              Text(
                'Admin Console is Web-Only',
                style: ObsidianText.screenTitle(),
              ),
              const SizedBox(height: 10),
              Text(
                'Signed in as $email (ADMIN). The Admin Spectator City Map runs on desktop web. '
                    'Please sign in with a CITIZEN or OPERATOR account on mobile.',
                style: ObsidianText.secondary(),
              ),
              const SizedBox(height: 24),
              ObsidianPrimaryButton(
                label: 'Sign Out',
                onPressed: onSignOut,
              ),
            ],
          ),
        ),
      ),
    );
  }
}
