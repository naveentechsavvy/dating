import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../app/router.dart';
import '../../../core/theme/app_spacing.dart';
import '../../../core/widgets/api_error.dart';
import '../../explore/application/explore_providers.dart';
import '../data/settings_repository.dart';

/// "Block" and "Report" for a person, as a popup menu. After either, the person disappears from the app,
/// so the user is taken back to the tabs.
class SafetyMenu extends ConsumerWidget {
  const SafetyMenu({super.key, required this.userId, required this.name, this.extraItems = const []});

  final String userId;
  final String name;

  /// Extra entries shown first: (value, label, action).
  final List<(String, String, VoidCallback)> extraItems;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return PopupMenuButton<String>(
      tooltip: 'More options',
      onSelected: (value) {
        for (final (v, _, action) in extraItems) {
          if (v == value) return action();
        }
        if (value == 'block') _block(context, ref);
        if (value == 'report') _report(context, ref);
      },
      itemBuilder: (_) => [
        for (final (v, label, _) in extraItems) PopupMenuItem(value: v, child: Text(label)),
        PopupMenuItem(value: 'report', child: Text('Report $name')),
        PopupMenuItem(value: 'block', child: Text('Block $name')),
      ],
    );
  }

  Future<void> _block(BuildContext context, WidgetRef ref) async {
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text('Block $name?'),
        content: const Text("You won't see each other anywhere, and any match ends. They won't be told."),
        actions: [
          TextButton(onPressed: () => Navigator.pop(context, false), child: const Text('Cancel')),
          FilledButton(onPressed: () => Navigator.pop(context, true), child: const Text('Block')),
        ],
      ),
    );
    if (confirmed != true || !context.mounted) return;
    try {
      await ref.read(settingsRepositoryProvider).block(userId);
      _afterSafetyAction(ref);
      if (context.mounted) {
        ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text('$name is blocked.')));
        context.go(AppRoutes.home);
      }
    } catch (e) {
      if (context.mounted) showErrorSnackBar(context, e);
    }
  }

  Future<void> _report(BuildContext context, WidgetRef ref) async {
    final reported = await showModalBottomSheet<bool>(
      context: context,
      isScrollControlled: true,
      showDragHandle: true,
      builder: (_) => ReportSheet(userId: userId, name: name),
    );
    if (reported == true && context.mounted) {
      _afterSafetyAction(ref);
      ScaffoldMessenger.of(
        context,
      ).showSnackBar(const SnackBar(content: Text('Thanks. Our moderators will review your report.')));
      context.go(AppRoutes.home);
    }
  }

  static void _afterSafetyAction(WidgetRef ref) {
    refreshAfterSwipe(ref.invalidate, matched: true);
  }
}

class ReportSheet extends ConsumerStatefulWidget {
  const ReportSheet({super.key, required this.userId, required this.name, this.messageId});

  final String userId;
  final String name;
  final String? messageId;

  @override
  ConsumerState<ReportSheet> createState() => _ReportSheetState();
}

class _ReportSheetState extends ConsumerState<ReportSheet> {
  ReportReason? _reason;
  bool _alsoBlock = true;
  bool _busy = false;
  final _details = TextEditingController();

  @override
  void dispose() {
    _details.dispose();
    super.dispose();
  }

  Future<void> _submit() async {
    setState(() => _busy = true);
    try {
      await ref
          .read(settingsRepositoryProvider)
          .report(widget.userId, _reason!, details: _details.text, messageId: widget.messageId, alsoBlock: _alsoBlock);
      if (mounted) Navigator.pop(context, true);
    } catch (e) {
      if (mounted) showErrorSnackBar(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: EdgeInsets.only(bottom: MediaQuery.viewInsetsOf(context).bottom),
      child: SafeArea(
        child: ListView(
          shrinkWrap: true,
          padding: const EdgeInsets.fromLTRB(AppSpacing.xl, 0, AppSpacing.xl, AppSpacing.xl),
          children: [
            Text('Report ${widget.name}', style: Theme.of(context).textTheme.titleLarge),
            const SizedBox(height: AppSpacing.sm),
            const Text('Your report is confidential. Moderators review every report.'),
            const SizedBox(height: AppSpacing.md),
            RadioGroup<ReportReason>(
              groupValue: _reason,
              onChanged: (r) => setState(() => _reason = r),
              child: Column(
                children: [
                  for (final r in ReportReason.values)
                    RadioListTile<ReportReason>(value: r, title: Text(r.label), contentPadding: EdgeInsets.zero),
                ],
              ),
            ),
            TextField(
              controller: _details,
              maxLength: 1000,
              maxLines: 3,
              decoration: const InputDecoration(labelText: 'What happened? (optional)', alignLabelWithHint: true),
            ),
            CheckboxListTile(
              value: _alsoBlock,
              onChanged: (v) => setState(() => _alsoBlock = v ?? false),
              contentPadding: EdgeInsets.zero,
              controlAffinity: ListTileControlAffinity.leading,
              title: Text('Also block ${widget.name}'),
            ),
            const SizedBox(height: AppSpacing.md),
            FilledButton(
              onPressed: _reason == null || _busy ? null : _submit,
              child: _busy
                  ? const SizedBox.square(dimension: 22, child: CircularProgressIndicator(strokeWidth: 2.5))
                  : const Text('Send report'),
            ),
          ],
        ),
      ),
    );
  }
}
