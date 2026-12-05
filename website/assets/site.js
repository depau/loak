// Phone menu
const nav = document.querySelector(".nav");
const toggle = nav?.querySelector(".nav-toggle");
toggle?.addEventListener("click", () => {
	toggle.setAttribute("aria-expanded", nav.classList.toggle("is-open"));
});
nav?.querySelectorAll(".nav-links a").forEach((a) => a.addEventListener("click", () => {
	nav.classList.remove("is-open");
	toggle.setAttribute("aria-expanded", "false");
}));

// Android phones get Obtainium first, as the phone design has it
if (/Android/i.test(navigator.userAgent)) {
	for (const a of document.querySelectorAll("[data-android-href]")) {
		a.href = a.dataset.androidHref;
		a.querySelector("span").textContent = a.dataset.androidLabel;
	}
}

// Download page: Stable/Nightly switch (#nightly opens Nightly) and each channel's latest release
const tabs = document.querySelectorAll("[data-channel-tab]");
const ua = navigator.userAgent;
const platform = navigator.userAgentData?.platform || ua;
document.documentElement.dataset.platform =
	/CrOS/i.test(ua) ? "web" :
	/Android/i.test(platform) ? "android" :
	/iPhone|iPad|iPod/i.test(platform) || (/Mac/i.test(platform) && navigator.maxTouchPoints > 1) ? "ios" :
	/Windows/i.test(platform) ? "windows" :
	/Mac/i.test(platform) ? "macos" :
	/Linux|X11/i.test(platform) ? "linux" : "web";
if (tabs.length) {
	const switching = document.querySelectorAll("main a[data-nightly-href]");
	for (const a of switching) a.dataset.stableHref = a.href;
	const show = (channel) => {
		document.documentElement.dataset.channel = channel;
		for (const tab of tabs) tab.setAttribute("aria-selected", tab.dataset.channelTab === channel);
		for (const a of switching) a.href = channel === "nightly" ? a.dataset.nightlyHref : a.dataset.stableHref;
	};
	const fromHash = () => show(location.hash === "#nightly" ? "nightly" : "stable");
	for (const tab of tabs) {
		tab.addEventListener("click", (event) => {
			event.preventDefault();
			const channel = tab.dataset.channelTab;
			history.replaceState(null, "", channel === "nightly" ? "#nightly" : location.pathname);
			show(channel);
		});
	}
	addEventListener("hashchange", fromHash);
	fromHash();

	const ago = (date) => {
		const minutes = (date - Date.now()) / 60000;
		const rtf = new Intl.RelativeTimeFormat("en", { numeric: "auto" });
		if (minutes > -60) return rtf.format(Math.round(minutes), "minute");
		if (minutes > -60 * 24) return rtf.format(Math.round(minutes / 60), "hour");
		return rtf.format(Math.round(minutes / 1440), "day");
	};
	for (const channel of ["stable", "nightly"]) {
		fetch(`https://repo.loak.app/${channel}/release.json`)
			.then((response) => (response.ok ? response.json() : null))
			.then((release) => {
				if (!release?.version) return;
				const date = new Date(release.date);
				for (const el of document.querySelectorAll(`[data-release="${channel}"]`)) {
					el.textContent = el.dataset.releaseTemplate
						.replace("{version}", release.version)
						.replace("{ago}", isNaN(date) ? "" : ` ${ago(date)}`);
				}
			})
			.catch(() => {});
	}
}

// Arm64 machines (Linux phones, Windows on Arm) get the Arm64 build from buttons offering one
// architecture. Firefox on Linux names the CPU in navigator.platform and its user agent;
// Chromium freezes both to x86 and only tells through its client hints. Firefox on Windows
// tells neither way and keeps x64, which Windows on Arm runs emulated.
const armButtons = document.querySelectorAll("a[data-arm-href]");
const useArm = () => {
	const nightly = document.documentElement.dataset.channel === "nightly";
	for (const a of armButtons) {
		a.dataset.stableHref = a.dataset.armHref;
		a.dataset.nightlyHref = a.dataset.armNightlyHref;
		a.textContent = a.dataset.armLabel;
		a.href = nightly ? a.dataset.nightlyHref : a.dataset.stableHref;
	}
};
if (armButtons.length) {
	if (/aarch64|arm64|armv8/i.test(`${navigator.platform} ${ua}`)) useArm();
	else navigator.userAgentData?.getHighEntropyValues(["architecture", "bitness"])
		.then(({ architecture, bitness }) => { if (architecture === "arm" && bitness === "64") useArm(); })
		.catch(() => {});
}

// The install page opens its channel's reference once, after selecting the channel.
const flatpakInstall = document.querySelector("[data-flatpak-install]");
if (flatpakInstall) {
	const nightly = location.hash === "#nightly";
	document.documentElement.dataset.channel = nightly ? "nightly" : "stable";
	const url = `https://repo.loak.app/flatpak/eu.depau.loak${nightly ? ".nightly" : ""}.flatpakref`;
	flatpakInstall.querySelector("[data-flatpak-file]").href = url;
	const open = flatpakInstall.querySelector("[data-flatpak-open]");
	open.href = `flatpak+${url}`;
	location.href = open.href;
}

// Dropdowns: one open at a time; a click outside or Escape closes them
const dropdowns = document.querySelectorAll("details.dropdown");
for (const d of dropdowns) {
	d.addEventListener("toggle", () => {
		if (d.open) for (const other of dropdowns) if (other !== d) other.open = false;
	});
}
document.addEventListener("click", (event) => {
	for (const d of dropdowns) if (d.open && !d.contains(event.target)) d.open = false;
});
document.addEventListener("keydown", (event) => {
	if (event.key !== "Escape") return;
	for (const d of dropdowns) {
		if (!d.open) continue;
		d.open = false;
		d.querySelector("summary").focus();
	}
});

// Copy buttons next to commands; innerText leaves out the other channel's hidden parts
for (const button of document.querySelectorAll(".copy")) {
	button.addEventListener("click", async () => {
		await navigator.clipboard.writeText(button.parentElement.querySelector("code").innerText);
		button.classList.add("is-copied");
		setTimeout(() => button.classList.remove("is-copied"), 1500);
	});
}
