(() => {
  const one = selector => document.querySelector(selector);
  const all = selector => [...document.querySelectorAll(selector)];
  const screens = all('.stage figure');
  const choices = all('.choice');
  const dialog = one('dialog');
  const big = one('dialog img');
  const expand = one('.expand');
  const tour = one('.tour');
  let current = 0;

  const label = () => choices[current].textContent.trim() + ' · ' + (current + 1) + ' / ' + screens.length;
  function refreshDialog() {
    const source = screens[current].querySelector('img');
    big.alt = source.alt;
    big.src = source.src;
    one('.dialogbar span').textContent = label();
  }

  function show(next) {
    current = (next + screens.length) % screens.length;
    screens.forEach((screen, i) => {
      screen.hidden = i !== current;
      if (i === current) choices[i].setAttribute('aria-current', 'true');
      else choices[i].removeAttribute('aria-current');
    });
    if (dialog.open) refreshDialog();
    else one('.reader').textContent = label() + '. ' + screens[current].querySelector('h2').textContent;
  }

  const fromHash = () => screens.findIndex(screen => '#' + screen.id === location.hash);
  function openViewer() {
    refreshDialog();
    dialog.showModal();
  }
  choices.forEach((choice, i) => {
    choice.addEventListener('click', event => {
      if (event.ctrlKey || event.metaKey || event.shiftKey) return;
      event.preventDefault();
      show(i);
    });
  });
  document.documentElement.classList.add('js');
  show(Math.max(0, fromHash()));
  window.addEventListener('hashchange', () => {
    const index = fromHash();
    if (index >= 0) {
      show(index);
      tour.scrollIntoView();
    }
  });
  one('.arrows').hidden = false;
  all('[data-step]').forEach(button => button.addEventListener('click', () => show(current + Number(button.dataset.step))));
  if (typeof dialog.showModal === 'function') {
    expand.hidden = false;
    expand.addEventListener('click', openViewer);
    all('figure a').forEach(link => link.addEventListener('click', event => {
      if (event.ctrlKey || event.metaKey || event.shiftKey) return;
      event.preventDefault();
      openViewer();
    }));
    one('.close').addEventListener('click', () => dialog.close());
    dialog.addEventListener('click', event => {
      if (event.target === dialog) dialog.close();
    });
    dialog.addEventListener('close', () => {
      if (!tour.contains(document.activeElement) || document.activeElement.closest('[hidden]')) expand.focus();
    });
  }
  document.addEventListener('keydown', event => {
    if (event.altKey || event.ctrlKey || event.metaKey) return;
    if (!dialog.open && !tour.contains(event.target)) return;
    if (event.key !== 'ArrowLeft' && event.key !== 'ArrowRight') return;
    event.preventDefault();
    show(current + (event.key === 'ArrowLeft' ? -1 : 1));
    if (!dialog.open && event.target.closest('.choice,figure')) choices[current].focus();
  });
})();
