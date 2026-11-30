import React from 'react';

interface State { error: Error | null }

/**
 * 渲染层错误边界：任何组件抛错时显示可恢复的提示，而不是整页白屏。
 * 主进程崩溃由 uncaughtException 兜底，这里补上 React 树自己的那一层。
 */
export class ErrorBoundary extends React.Component<{ children: React.ReactNode }, State> {
  state: State = { error: null };

  static getDerivedStateFromError(error: Error): State {
    return { error };
  }

  componentDidCatch(error: Error, info: React.ErrorInfo): void {
    console.error('renderer crashed', error, info.componentStack);
  }

  render(): React.ReactNode {
    const { error } = this.state;
    if (!error) return this.props.children;
    return (
      <div className="boot" data-testid="crash">
        <div className="boot-logo">GBA Studio</div>
        <div className="boot-sub">界面出现异常：{error.message}</div>
        <button className="btn primary" style={{ marginTop: 16 }} onClick={() => this.setState({ error: null })}>
          重试 / Retry
        </button>
      </div>
    );
  }
}
