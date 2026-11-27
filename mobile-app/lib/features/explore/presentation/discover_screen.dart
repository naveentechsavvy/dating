import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../app/router.dart';
import '../../../core/network/api_exception.dart';
import '../../../core/theme/app_colors.dart';
import '../../../core/theme/app_spacing.dart';
import '../../../core/widgets/api_error.dart';
import '../../../core/widgets/form_section.dart';
import '../../../core/widgets/state_views.dart';
import '../../profile/data/profile_models.dart';
import '../../notifications/notifications.dart';
import '../application/explore_providers.dart';
import '../data/explore_models.dart';
import '../data/explore_repository.dart';
import 'profile_card_view.dart';

class DiscoverScreen extends ConsumerStatefulWidget {
  const DiscoverScreen({super.key});

  @override
  ConsumerState<DiscoverScreen> createState() => _DiscoverScreenState();
}

class _DiscoverScreenState extends ConsumerState<DiscoverScreen> {
  FeedKind _kind = FeedKind.topPicks;
  bool _busy = false;

  Future<void> _answer(ProfileCard card, SwipeAction action, {LikeOptions? options}) async {
    setState(() => _busy = true);
    try {
      final result = await ref.read(feedProvider(_kind).notifier).answer(card, action, options: options);
      if (mounted && result != null && result.matched) await showMatchDialog(context, card);
    } catch (e) {
      if (!mounted) return;
      if (e is ApiException && e.code == 'DAILY_SUPER_LIKE_LIMIT') {
        await showPremiumFeatureSheet(
          context,
          icon: Icons.star_rounded,
          title: "You've used today's Super Likes",
          message: 'You get more tomorrow. Premium gives you 5 a day.',
        );
      } else {
        showErrorSnackBar(context, e);
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  /// A like with an optional comment, about the whole profile or one photo or prompt.
  Future<void> _likeWithComment(ProfileCard card, LikeTarget target) async {
    final comment = await showLikeSheet(context, card: card, target: target);
    if (comment == null) return;
    await _answer(
      card,
      SwipeAction.like,
      options: LikeOptions(comment: comment, photoId: target.photoId, promptId: target.promptId),
    );
  }

  Future<void> _superLike(ProfileCard card) =>
      _answer(card, SwipeAction.like, options: const LikeOptions(superLike: true));

  Future<void> _undo() async {
    final perks = ref.read(perksProvider).value;
    if (perks != null && !perks.canUndo) {
      await showPremiumFeatureSheet(
        context,
        icon: Icons.undo_rounded,
        title: 'Undo is a Premium feature',
        message: 'Passed on someone by mistake? Premium lets you take back your last pass.',
      );
      return;
    }
    setState(() => _busy = true);
    try {
      await ref.read(feedProvider(_kind).notifier).undo();
    } catch (e) {
      if (mounted) showErrorSnackBar(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final feed = ref.watch(feedProvider(_kind));
    final perks = ref.watch(perksProvider).value;
    return Scaffold(
      appBar: AppBar(
        title: const Text('Discover'),
        actions: [
          _BoostButton(perks: perks),
          const NotificationBell(),
        ],
        bottom: PreferredSize(
          preferredSize: const Size.fromHeight(56),
          child: Padding(
            padding: const EdgeInsets.fromLTRB(AppSpacing.lg, 0, AppSpacing.lg, AppSpacing.sm),
            child: SegmentedButton<FeedKind>(
              segments: const [
                ButtonSegment(value: FeedKind.topPicks, label: Text("Today's picks")),
                ButtonSegment(value: FeedKind.explore, label: Text('Explore')),
              ],
              selected: {_kind},
              onSelectionChanged: (s) => setState(() => _kind = s.first),
            ),
          ),
        ),
      ),
      body: switch (feed) {
        AsyncData(:final value) when value.isEmpty => _EmptyFeed(
          kind: _kind,
          onRefresh: () => ref.invalidate(feedProvider(_kind)),
          onBrowseExplore: () => setState(() => _kind = FeedKind.explore),
          onUndo: _busy ? null : _undo,
        ),
        AsyncData(:final value) => Column(
          children: [
            Expanded(
              child: SwipeDeckCard(
                key: ValueKey(value.first.userId),
                enabled: !_busy,
                onSwipe: (action) => _answer(value.first, action),
                child: ProfileCardView(
                  card: value.first,
                  deckMode: true,
                  onLikeItem: _busy ? null : (target) => _likeWithComment(value.first, target),
                ),
              ),
            ),
            AnswerButtons(
              busy: _busy,
              onPass: () => _answer(value.first, SwipeAction.pass),
              onLike: () => _answer(value.first, SwipeAction.like),
              onSuperLike: () => _superLike(value.first),
              superLikesLeft: perks?.superLikesLeft,
              onUndo: _undo,
            ),
          ],
        ),
        AsyncError(:final error) => ErrorView(
          title: "Couldn't load people",
          message: errorMessage(error),
          onRetry: () => ref.invalidate(feedProvider(_kind)),
        ),
        _ => const LoadingView(),
      },
    );
  }
}

/// The top card of the stack. Drag it right to like or left to pass; it tilts and shows LIKE or NOPE as it
/// moves. Vertical drags still scroll the profile inside it.
class SwipeDeckCard extends StatefulWidget {
  const SwipeDeckCard({super.key, required this.child, required this.onSwipe, this.enabled = true});

  final Widget child;
  final Future<void> Function(SwipeAction action) onSwipe;
  final bool enabled;

  @override
  State<SwipeDeckCard> createState() => _SwipeDeckCardState();
}

class _SwipeDeckCardState extends State<SwipeDeckCard> with SingleTickerProviderStateMixin {
  late final AnimationController _controller;
  Animation<double>? _animation;
  double _dx = 0;

  @override
  void initState() {
    super.initState();
    _controller = AnimationController(vsync: this, duration: const Duration(milliseconds: 220))..addListener(_tick);
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  void _tick() => setState(() => _dx = _animation!.value);

  Future<void> _animateTo(double target) {
    _animation = Tween(begin: _dx, end: target).animate(CurvedAnimation(parent: _controller, curve: Curves.easeOut));
    return _controller.forward(from: 0);
  }

  Future<void> _release(double width, double velocity) async {
    final passedThreshold = _dx.abs() > width * 0.28 || velocity.abs() > 900;
    if (!passedThreshold) {
      await _animateTo(0);
      return;
    }
    final right = (_dx == 0 ? velocity : _dx) > 0;
    await _animateTo((right ? 1 : -1) * width * 1.4);
    await widget.onSwipe(right ? SwipeAction.like : SwipeAction.pass);
    // Still here: the answer failed (e.g. no likes left today), so the card comes back.
    if (mounted) await _animateTo(0);
  }

  @override
  Widget build(BuildContext context) {
    return LayoutBuilder(
      builder: (context, constraints) {
        final width = constraints.maxWidth;
        final progress = (_dx / (width * 0.28)).clamp(-1.0, 1.0);
        return GestureDetector(
          onHorizontalDragUpdate: widget.enabled ? (d) => setState(() => _dx += d.delta.dx) : null,
          onHorizontalDragEnd: widget.enabled ? (d) => _release(width, d.velocity.pixelsPerSecond.dx) : null,
          child: Transform.translate(
            offset: Offset(_dx, 0),
            child: Transform.rotate(
              angle: _dx / width * 0.2,
              child: Stack(
                children: [
                  Positioned.fill(child: widget.child),
                  if (progress > 0.05)
                    _StampLabel(text: 'LIKE', color: context.colors.success, opacity: progress, alignLeft: true),
                  if (progress < -0.05)
                    _StampLabel(text: 'NOPE', color: context.colors.error, opacity: -progress, alignLeft: false),
                ],
              ),
            ),
          ),
        );
      },
    );
  }
}

class _StampLabel extends StatelessWidget {
  const _StampLabel({required this.text, required this.color, required this.opacity, required this.alignLeft});

  final String text;
  final Color color;
  final double opacity;
  final bool alignLeft;

  @override
  Widget build(BuildContext context) {
    return Positioned(
      top: AppSpacing.xxl,
      left: alignLeft ? AppSpacing.xxl : null,
      right: alignLeft ? null : AppSpacing.xxl,
      child: IgnorePointer(
        child: Opacity(
          opacity: opacity,
          child: Transform.rotate(
            angle: alignLeft ? -0.25 : 0.25,
            child: Container(
              padding: const EdgeInsets.symmetric(horizontal: AppSpacing.md, vertical: AppSpacing.xs),
              decoration: BoxDecoration(
                color: Colors.white.withValues(alpha: 0.85),
                border: Border.all(color: color, width: 3),
                borderRadius: BorderRadius.circular(AppRadius.sm),
              ),
              child: Text(
                text,
                style: TextStyle(color: color, fontSize: 28, fontWeight: FontWeight.w800, letterSpacing: 2),
              ),
            ),
          ),
        ),
      ),
    );
  }
}

/// Pass and Like, plus Undo and Super Like when given. Used here and on profile pages.
class AnswerButtons extends StatelessWidget {
  const AnswerButtons({
    super.key,
    required this.busy,
    required this.onPass,
    required this.onLike,
    this.onSuperLike,
    this.superLikesLeft,
    this.onUndo,
  });

  final bool busy;
  final VoidCallback onPass;
  final VoidCallback onLike;
  final VoidCallback? onSuperLike;

  /// Shown on the Super Like button; null while unknown.
  final int? superLikesLeft;
  final VoidCallback? onUndo;

  @override
  Widget build(BuildContext context) {
    return SafeArea(
      top: false,
      child: Padding(
        padding: const EdgeInsets.fromLTRB(AppSpacing.lg, AppSpacing.sm, AppSpacing.lg, AppSpacing.md),
        child: Row(
          mainAxisAlignment: MainAxisAlignment.spaceEvenly,
          crossAxisAlignment: CrossAxisAlignment.end,
          children: [
            if (onUndo != null)
              _RoundAction(
                icon: Icons.undo_rounded,
                label: 'Undo',
                color: context.colors.warning,
                size: 48,
                onPressed: busy ? null : onUndo,
              ),
            _RoundAction(
              icon: Icons.close_rounded,
              label: 'Pass',
              color: context.colors.inkMuted,
              size: 60,
              onPressed: busy ? null : onPass,
            ),
            if (onSuperLike != null)
              _RoundAction(
                icon: Icons.star_rounded,
                label: superLikesLeft == null ? 'Super Like' : 'Super Like · $superLikesLeft',
                color: context.colors.verified,
                size: 48,
                onPressed: busy ? null : onSuperLike,
              ),
            _RoundAction(
              icon: Icons.favorite_rounded,
              label: 'Like',
              color: context.colors.primary,
              size: 60,
              filled: true,
              onPressed: busy ? null : onLike,
            ),
          ],
        ),
      ),
    );
  }
}

class _RoundAction extends StatelessWidget {
  const _RoundAction({
    required this.icon,
    required this.label,
    required this.color,
    required this.size,
    required this.onPressed,
    this.filled = false,
  });

  final IconData icon;
  final String label;
  final Color color;
  final double size;
  final VoidCallback? onPressed;
  final bool filled;

  @override
  Widget build(BuildContext context) {
    final enabled = onPressed != null;
    final tint = enabled ? color : context.colors.inkSubtle;
    return Flexible(
      child: InkWell(
        onTap: onPressed,
        customBorder: const CircleBorder(),
        child: Padding(
          padding: const EdgeInsets.all(AppSpacing.xs),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              Container(
                width: size,
                height: size,
                decoration: BoxDecoration(
                  shape: BoxShape.circle,
                  color: filled ? tint : context.colors.surface,
                  border: filled ? null : Border.all(color: tint.withValues(alpha: 0.5), width: 1.5),
                  boxShadow: [
                    BoxShadow(color: Colors.black.withValues(alpha: 0.06), blurRadius: 8, offset: const Offset(0, 2)),
                  ],
                ),
                child: Icon(icon, color: filled ? context.colors.onPrimary : tint, size: size * 0.48),
              ),
              const SizedBox(height: AppSpacing.xs),
              Text(
                label,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                textAlign: TextAlign.center,
                style: Theme.of(context).textTheme.labelSmall?.copyWith(color: context.colors.inkMuted),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

/// Boost: shows when a boost is running, or explains it.
class _BoostButton extends ConsumerWidget {
  const _BoostButton({required this.perks});

  final Perks? perks;

  Future<void> _boost(BuildContext context, WidgetRef ref) async {
    final p = perks;
    if (p == null) return;
    final time = MaterialLocalizations.of(context);
    String clock(DateTime t) => time.formatTimeOfDay(TimeOfDay.fromDateTime(t.toLocal()));
    if (!p.canBoost) {
      await showPremiumFeatureSheet(
        context,
        icon: Icons.bolt_rounded,
        title: 'Boost is a Premium feature',
        message: 'Be one of the first people others see in Discover for 30 minutes, once a day.',
      );
      return;
    }
    final messenger = ScaffoldMessenger.of(context);
    if (p.boostActiveUntil != null) {
      messenger.showSnackBar(SnackBar(content: Text("You're boosted until ${clock(p.boostActiveUntil!)}.")));
      return;
    }
    if (p.boostAvailableAt != null) {
      messenger.showSnackBar(SnackBar(content: Text('Your next boost is available at ${clock(p.boostAvailableAt!)}.')));
      return;
    }
    try {
      await ref.read(exploreRepositoryProvider).boost();
      ref.invalidate(perksProvider);
      messenger.showSnackBar(
        const SnackBar(content: Text('Boosted! You are shown first in Discover for the next 30 minutes.')),
      );
    } catch (e) {
      if (context.mounted) showErrorSnackBar(context, e);
    }
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final active = perks?.boostActiveUntil != null;
    return IconButton(
      tooltip: active ? 'Boost is on' : 'Boost',
      onPressed: perks == null ? null : () => _boost(context, ref),
      icon: Icon(Icons.bolt_rounded, color: active ? context.colors.warning : null),
    );
  }
}

/// Explains a Premium feature, with a link to the Premium page. Never pretends the feature ran.
Future<void> showPremiumFeatureSheet(
  BuildContext context, {
  required IconData icon,
  required String title,
  required String message,
}) {
  return showModalBottomSheet<void>(
    context: context,
    showDragHandle: true,
    builder: (sheetContext) {
      final text = Theme.of(sheetContext).textTheme;
      return SafeArea(
        child: Padding(
          padding: const EdgeInsets.fromLTRB(AppSpacing.xl, 0, AppSpacing.xl, AppSpacing.xl),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              IconBadge(icon: icon),
              const SizedBox(height: AppSpacing.lg),
              Text(title, textAlign: TextAlign.center, style: text.titleLarge),
              const SizedBox(height: AppSpacing.sm),
              Text(
                message,
                textAlign: TextAlign.center,
                style: text.bodyMedium?.copyWith(color: context.colors.inkMuted),
              ),
              const SizedBox(height: AppSpacing.xl),
              FilledButton(
                onPressed: () {
                  Navigator.pop(sheetContext);
                  context.push(AppRoutes.premium);
                },
                style: FilledButton.styleFrom(minimumSize: const Size.fromHeight(48)),
                child: const Text('About Premium'),
              ),
              TextButton(onPressed: () => Navigator.pop(sheetContext), child: const Text('Not now')),
            ],
          ),
        ),
      );
    },
  );
}

/// Asks for an optional comment to send with a like. Returns the comment ('' for none), or null if cancelled.
Future<String?> showLikeSheet(BuildContext context, {required ProfileCard card, required LikeTarget target}) {
  return showModalBottomSheet<String>(
    context: context,
    showDragHandle: true,
    isScrollControlled: true,
    builder: (_) => _LikeSheet(card: card, target: target),
  );
}

class _LikeSheet extends StatefulWidget {
  const _LikeSheet({required this.card, required this.target});

  final ProfileCard card;
  final LikeTarget target;

  @override
  State<_LikeSheet> createState() => _LikeSheetState();
}

class _LikeSheetState extends State<_LikeSheet> {
  final _comment = TextEditingController();

  @override
  void dispose() {
    _comment.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final text = Theme.of(context).textTheme;
    return Padding(
      padding: EdgeInsets.fromLTRB(
        AppSpacing.xl,
        0,
        AppSpacing.xl,
        AppSpacing.xl + MediaQuery.viewInsetsOf(context).bottom,
      ),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Text('Like ${widget.card.displayName}', style: text.titleLarge),
          const SizedBox(height: AppSpacing.xs),
          Text(widget.target.label, style: text.bodyMedium?.copyWith(color: context.colors.inkMuted)),
          const SizedBox(height: AppSpacing.lg),
          TextField(
            controller: _comment,
            autofocus: true,
            maxLength: 300,
            minLines: 1,
            maxLines: 4,
            textCapitalization: TextCapitalization.sentences,
            decoration: const InputDecoration(
              labelText: 'Add a comment (optional)',
              helperText: 'A comment makes a reply more likely.',
            ),
          ),
          const SizedBox(height: AppSpacing.lg),
          FilledButton.icon(
            onPressed: () => Navigator.pop(context, _comment.text.trim()),
            style: FilledButton.styleFrom(minimumSize: const Size.fromHeight(48)),
            icon: const Icon(Icons.favorite_rounded),
            label: const Text('Send like'),
          ),
        ],
      ),
    );
  }
}

class _EmptyFeed extends StatelessWidget {
  const _EmptyFeed({required this.kind, required this.onRefresh, required this.onBrowseExplore, this.onUndo});

  final FeedKind kind;
  final VoidCallback onRefresh;
  final VoidCallback onBrowseExplore;
  final VoidCallback? onUndo;

  @override
  Widget build(BuildContext context) {
    final text = Theme.of(context).textTheme;
    final picks = kind == FeedKind.topPicks;
    final (title, message) = picks
        ? ("That's everyone for today", "You've seen all of today's picks. New picks arrive tomorrow.")
        : (
            'No one new nearby yet',
            'No one new matches your preferences right now. '
                'Widening your age range or distance shows more people.',
          );
    return Center(
      child: SingleChildScrollView(
        padding: AppSpacing.screen,
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            IconBadge(icon: picks ? Icons.auto_awesome_rounded : Icons.travel_explore_rounded, size: 72),
            const SizedBox(height: AppSpacing.xl),
            Text(title, textAlign: TextAlign.center, style: text.titleLarge),
            const SizedBox(height: AppSpacing.sm),
            Text(
              message,
              textAlign: TextAlign.center,
              style: text.bodyLarge?.copyWith(color: context.colors.inkMuted),
            ),
            const SizedBox(height: AppSpacing.xl),
            if (picks)
              FilledButton.icon(
                onPressed: onBrowseExplore,
                icon: const Icon(Icons.explore_rounded),
                label: const Text('Browse Explore'),
              )
            else
              FilledButton.icon(
                onPressed: () => context.push(AppRoutes.editStep(OnboardingStep.preferences)),
                icon: const Icon(Icons.tune_rounded),
                label: const Text('Edit my preferences'),
              ),
            const SizedBox(height: AppSpacing.sm),
            Wrap(
              alignment: WrapAlignment.center,
              children: [
                TextButton.icon(
                  onPressed: onRefresh,
                  icon: const Icon(Icons.refresh_rounded),
                  label: const Text('Check again'),
                ),
                if (onUndo != null)
                  TextButton.icon(
                    onPressed: onUndo,
                    icon: const Icon(Icons.undo_rounded),
                    label: const Text('Undo last pass'),
                  ),
              ],
            ),
          ],
        ),
      ),
    );
  }
}
