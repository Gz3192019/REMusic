import 'package:flutter/material.dart';

import '../design/tokens.dart';
import 'pressable.dart';

/// 空状态 / 错误状态的统一版式。
///
/// 空状态最容易被写成一句「暂无数据」——那对用户没有任何帮助。
/// 这里强制要求三件事：说清为什么空、给出下一步能点的按钮、图标用强调色淡底而不是灰色。
class EmptyState extends StatelessWidget {
  const EmptyState({
    super.key,
    required this.icon,
    required this.title,
    this.message,
    this.actionLabel,
    this.onAction,
    this.secondaryLabel,
    this.onSecondary,
    this.compact = false,
  });

  final IconData icon;
  final String title;
  final String? message;
  final String? actionLabel;
  final VoidCallback? onAction;
  final String? secondaryLabel;
  final VoidCallback? onSecondary;
  final bool compact;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    final TextTheme t = context.t;

    return Center(
      child: SingleChildScrollView(
        padding: EdgeInsets.symmetric(
          horizontal: Insets.xxl,
          vertical: compact ? Insets.lg : Insets.xxl,
        ),
        child: ConstrainedBox(
          constraints: const BoxConstraints(maxWidth: 340),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: <Widget>[
              Container(
                width: compact ? 56 : 72,
                height: compact ? 56 : 72,
                decoration: BoxDecoration(
                  color: c.accentSoft,
                  shape: BoxShape.circle,
                ),
                alignment: Alignment.center,
                child: Icon(
                  icon,
                  size: compact ? 26 : 32,
                  color: c.accent,
                ),
              ),
              SizedBox(height: compact ? 16 : 22),
              Text(
                title,
                textAlign: TextAlign.center,
                style: t.titleMedium,
              ),
              if (message != null) ...<Widget>[
                const SizedBox(height: 8),
                Text(
                  message!,
                  textAlign: TextAlign.center,
                  style: t.bodyMedium?.copyWith(color: c.textTertiary),
                ),
              ],
              if (actionLabel != null) ...<Widget>[
                const SizedBox(height: 22),
                FilledButton(
                  onPressed: onAction,
                  child: Text(actionLabel!),
                ),
              ],
              if (secondaryLabel != null) ...<Widget>[
                const SizedBox(height: 4),
                TextButton(
                  onPressed: onSecondary,
                  child: Text(secondaryLabel!),
                ),
              ],
            ],
          ),
        ),
      ),
    );
  }
}

/// 出错时用同一个版式，只是图标和按钮语义不同 —— 用户不需要分辨两套视觉。
class ErrorState extends StatelessWidget {
  const ErrorState({
    super.key,
    required this.message,
    this.onRetry,
    this.title = '出了点问题',
  });

  final String title;
  final String message;
  final VoidCallback? onRetry;

  @override
  Widget build(BuildContext context) {
    return EmptyState(
      icon: Icons.error_outline,
      title: title,
      message: message,
      actionLabel: onRetry == null ? null : '重试',
      onAction: onRetry,
    );
  }
}

/// 顶部一条可关闭的提示条（权限缺失、扫描失败、播放异常）。
class InlineBanner extends StatelessWidget {
  const InlineBanner({
    super.key,
    required this.icon,
    required this.message,
    this.actionLabel,
    this.onAction,
    this.onClose,
    this.tone = BannerTone.warning,
  });

  final IconData icon;
  final String message;
  final String? actionLabel;
  final VoidCallback? onAction;
  final VoidCallback? onClose;
  final BannerTone tone;

  @override
  Widget build(BuildContext context) {
    final AppColors c = context.c;
    final Color base = switch (tone) {
      BannerTone.warning => c.accent,
      BannerTone.error => c.danger,
      BannerTone.info => c.textSecondary,
    };

    return Container(
      margin: const EdgeInsets.fromLTRB(Insets.page, 8, Insets.page, 4),
      padding: const EdgeInsets.fromLTRB(14, 10, 8, 10),
      decoration: BoxDecoration(
        color: base.withValues(alpha: 0.10),
        // 警告 / 错误 / 提示横幅和 SnackBar 共用同一套气泡尾角语法。
        borderRadius: Radii.bubbleIncoming,
        border: Border.all(
          color: c.hairline.withValues(alpha: 0.55),
          width: 0.5,
        ),
      ),
      child: Row(
        children: <Widget>[
          Icon(icon, size: 18, color: base),
          const SizedBox(width: 10),
          Expanded(
            child: Text(
              message,
              style: context.t.bodySmall?.copyWith(color: c.text),
            ),
          ),
          if (actionLabel != null)
            TextButton(
              onPressed: onAction,
              style: TextButton.styleFrom(
                foregroundColor: base,
                minimumSize: const Size(0, 32),
                padding: const EdgeInsets.symmetric(horizontal: 10),
              ),
              child: Text(actionLabel!),
            ),
          if (onClose != null)
            Pressable(
              onTap: onClose,
              child: Padding(
                padding: const EdgeInsets.all(6),
                child: Icon(Icons.close, size: 16, color: c.textTertiary),
              ),
            ),
        ],
      ),
    );
  }
}

enum BannerTone { info, warning, error }
