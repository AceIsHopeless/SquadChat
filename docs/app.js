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
  document.getElementById('download-status').textContent = `Signed Android release · View ${release.version} release notes`;
  document.getElementById('download-status').setAttribute('href', release.releaseUrl);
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
