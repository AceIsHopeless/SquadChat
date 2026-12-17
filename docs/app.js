(() => {
  const release = window.SQUADCHAT_RELEASE;
  const download = document.getElementById('download-button');
  const heroDownload = document.getElementById('hero-download');
  document.getElementById('version').textContent = release.version;
  document.getElementById('footer-version').textContent = release.version;
  document.getElementById('size').textContent = release.fileSize;
  document.getElementById('date').textContent = release.releaseDate;
  download.href = release.apkUrl;
  heroDownload.href = release.apkUrl;
  if (release.releaseDate === 'Pending verified release') {
    download.setAttribute('aria-disabled', 'true');
    heroDownload.setAttribute('aria-disabled', 'true');
    document.getElementById('download-status').textContent = 'Download link will be active after the verified release.';
  }
  const observer = new IntersectionObserver((entries) => {
    entries.forEach((entry) => {
      if (entry.isIntersecting) {
        entry.target.classList.add('visible');
        observer.unobserve(entry.target);
      }
    });
  }, { threshold: 0.12 });
  document.querySelectorAll('.feature-grid article, .shots figure, .install').forEach((item) => observer.observe(item));
})();
