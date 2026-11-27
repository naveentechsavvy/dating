import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:share_plus/share_plus.dart';

import '../../../core/theme/app_colors.dart';
import '../../../core/theme/app_spacing.dart';
import '../../../core/widgets/api_error.dart';
import '../../explore/data/explore_models.dart';

/// Shares the plan for a date (who, when, where) through the phone's share sheet, e.g. to a friend on
/// WhatsApp, so someone knows where you are. Nothing is sent to our servers.
typedef DateSharer = Future<void> Function(String text);

final dateSharerProvider = Provider<DateSharer>(
  (ref) => (text) async {
    await SharePlus.instance.share(ShareParams(text: text, subject: 'My date plan'));
  },
);

Future<void> showShareDateSheet(BuildContext context, ProfileCard person) {
  return showModalBottomSheet<void>(
    context: context,
    showDragHandle: true,
    isScrollControlled: true,
    builder: (_) => _ShareDateSheet(person: person),
  );
}

class _ShareDateSheet extends ConsumerStatefulWidget {
  const _ShareDateSheet({required this.person});

  final ProfileCard person;

  @override
  ConsumerState<_ShareDateSheet> createState() => _ShareDateSheetState();
}

class _ShareDateSheetState extends ConsumerState<_ShareDateSheet> {
  final _place = TextEditingController();
  final _note = TextEditingController();
  DateTime? _when;

  @override
  void dispose() {
    _place.dispose();
    _note.dispose();
    super.dispose();
  }

  Future<void> _pickTime() async {
    final now = DateTime.now();
    final date = await showDatePicker(
      context: context,
      firstDate: DateTime(now.year, now.month, now.day),
      lastDate: now.add(const Duration(days: 60)),
      initialDate: _when ?? now,
    );
    if (date == null || !mounted) return;
    final time = await showTimePicker(
      context: context,
      initialTime: _when == null ? const TimeOfDay(hour: 19, minute: 0) : TimeOfDay.fromDateTime(_when!),
    );
    if (time == null) return;
    setState(() => _when = DateTime(date.year, date.month, date.day, time.hour, time.minute));
  }

  String _format(DateTime t) {
    final l = MaterialLocalizations.of(context);
    return '${l.formatFullDate(t)}, ${l.formatTimeOfDay(TimeOfDay.fromDateTime(t))}';
  }

  /// The message a friend receives.
  String _message() {
    final p = widget.person;
    final lines = <String>[
      "I'm going on a date and wanted someone to know the plan.",
      '',
      'Who: ${p.title}${p.city == null ? '' : ' (${p.city})'}',
      'When: ${_format(_when!)}',
      'Where: ${_place.text.trim()}',
      if (_note.text.trim().isNotEmpty) 'Note: ${_note.text.trim()}',
      '',
      "If you don't hear from me by ${_format(_when!.add(const Duration(hours: 3)))}, please check on me.",
    ];
    return lines.join('\n');
  }

  Future<void> _share() async {
    try {
      await ref.read(dateSharerProvider)(_message());
      if (mounted) Navigator.pop(context);
    } catch (e) {
      if (mounted) showErrorSnackBar(context, e);
    }
  }

  @override
  Widget build(BuildContext context) {
    final text = Theme.of(context).textTheme;
    final ready = _when != null && _place.text.trim().isNotEmpty;
    return Padding(
      padding: EdgeInsets.fromLTRB(
        AppSpacing.xl,
        0,
        AppSpacing.xl,
        AppSpacing.xl + MediaQuery.viewInsetsOf(context).bottom,
      ),
      child: SingleChildScrollView(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Row(
              children: [
                Icon(Icons.shield_outlined, color: context.colors.success),
                const SizedBox(width: AppSpacing.sm),
                Expanded(child: Text('Share my date plan', style: text.titleLarge)),
              ],
            ),
            const SizedBox(height: AppSpacing.sm),
            Text(
              'Send the details to someone you trust, so they know where you are. '
              'It goes through your own apps (like WhatsApp or SMS); nothing is shared with '
              '${widget.person.displayName}.',
              style: text.bodyMedium?.copyWith(color: context.colors.inkMuted),
            ),
            const SizedBox(height: AppSpacing.lg),
            InkWell(
              onTap: _pickTime,
              borderRadius: BorderRadius.circular(AppRadius.md),
              child: InputDecorator(
                decoration: const InputDecoration(labelText: 'When', prefixIcon: Icon(Icons.event_outlined)),
                child: Text(_when == null ? 'Choose date and time' : _format(_when!)),
              ),
            ),
            const SizedBox(height: AppSpacing.md),
            TextField(
              controller: _place,
              maxLength: 150,
              textCapitalization: TextCapitalization.words,
              decoration: const InputDecoration(
                labelText: 'Where',
                hintText: 'e.g. Café name, street, area',
                prefixIcon: Icon(Icons.place_outlined),
              ),
              onChanged: (_) => setState(() {}),
            ),
            const SizedBox(height: AppSpacing.sm),
            TextField(
              controller: _note,
              maxLength: 200,
              textCapitalization: TextCapitalization.sentences,
              decoration: const InputDecoration(labelText: 'Note (optional)', prefixIcon: Icon(Icons.notes)),
            ),
            const SizedBox(height: AppSpacing.lg),
            FilledButton.icon(
              onPressed: ready ? _share : null,
              style: FilledButton.styleFrom(minimumSize: const Size.fromHeight(48)),
              icon: const Icon(Icons.share_rounded),
              label: const Text('Share'),
            ),
          ],
        ),
      ),
    );
  }
}
