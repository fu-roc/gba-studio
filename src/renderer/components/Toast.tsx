import React, { useEffect, useRef, useState } from 'react';

/** 全局轻提示。App 层通过 toastRef 调用 show() */
export interface ToastHandle { show: (msg: string) => void }

export const Toast = React.forwardRef<ToastHandle>(function Toast(_props, ref) {
  const [message, setMessage] = useState('');
  const [visible, setVisible] = useState(false);
  const timer = useRef(0);

  React.useImperativeHandle(ref, () => ({
    show(msg: string) {
      setMessage(msg);
      setVisible(true);
      window.clearTimeout(timer.current);
      timer.current = window.setTimeout(() => setVisible(false), 2200);
    },
  }));

  useEffect(() => () => window.clearTimeout(timer.current), []);

  return <div className={'toast' + (visible ? ' show' : '')} role="status" aria-live="polite">{message}</div>;
});
