import 'package:material_ui/material_ui.dart';

import '../../core/api/system_api.dart';

/// Shows whether each part of LifePilot is running.
class StatusScreen extends StatefulWidget {
  const StatusScreen({required this.api, super.key});

  final SystemApi api;

  @override
  State<StatusScreen> createState() => _StatusScreenState();
}

class _StatusScreenState extends State<StatusScreen> {
  SystemInfo? _info;
  bool _loading = true;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    setState(() => _loading = true);
    SystemInfo? info;
    try {
      info = await widget.api.fetchInfo();
    } on CoreUnavailable {
      info = null;
    }
    if (!mounted) return;
    setState(() {
      _info = info;
      _loading = false;
    });
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('LifePilot AI')),
      body: SafeArea(
        child: _loading
            ? const Center(
                child: CircularProgressIndicator(
                  semanticsLabel: 'Checking status',
                ),
              )
            : _StatusList(info: _info, onCheckAgain: _load),
      ),
    );
  }
}

class _StatusList extends StatelessWidget {
  const _StatusList({required this.info, required this.onCheckAgain});

  final SystemInfo? info;
  final VoidCallback onCheckAgain;

  @override
  Widget build(BuildContext context) {
    final info = this.info;
    return ListView(
      padding: const .all(16),
      children: [
        if (info == null)
          const Padding(
            padding: .only(bottom: 16),
            child: Text(
              "Can't reach LifePilot. Check your connection, then try again.",
            ),
          ),
        _ComponentTile(name: 'Core service', state: info == null ? .down : .up),
        // Without an answer from core, the other states are not known.
        _ComponentTile(name: 'Database', state: info?.database),
        _ComponentTile(name: 'AI service', state: info?.ai),
        const SizedBox(height: 16),
        FilledButton(onPressed: onCheckAgain, child: const Text('Check again')),
        if (info != null)
          Padding(
            padding: const .only(top: 16),
            child: Text('Version ${info.version}', textAlign: .center),
          ),
      ],
    );
  }
}

class _ComponentTile extends StatelessWidget {
  const _ComponentTile({required this.name, required this.state});

  final String name;
  final ComponentState? state;

  @override
  Widget build(BuildContext context) {
    final colors = Theme.of(context).colorScheme;
    final (icon, color, label) = switch (state) {
      .up => (Icons.check_circle, colors.primary, 'Up'),
      .down => (Icons.error, colors.error, 'Down'),
      null => (Icons.help_outline, colors.outline, 'Unknown'),
    };
    return MergeSemantics(
      child: ListTile(
        leading: Icon(icon, color: color),
        title: Text(name),
        trailing: Text(label, style: Theme.of(context).textTheme.labelLarge),
      ),
    );
  }
}
