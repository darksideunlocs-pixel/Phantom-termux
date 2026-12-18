package com.termux.app.phantom;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.HashSet;
import java.util.Set;
import java.util.Locale;

/**
 * Curated catalog of official downloads and owner-authorized recovery resources.
 * Links open publisher/carrier support pages; this app does not bypass device locks.
 */
public final class PhantomToolCatalogActivity extends Activity {
    private static final class Tool {
        final String name, category, platforms, summary, url;
        Tool(String n, String c, String p, String s, String u) {
            name=n; category=c; platforms=p; summary=s; url=u;
        }
        boolean matches(String q) {
            String all=(name+" "+category+" "+platforms+" "+summary).toLowerCase(Locale.ROOT);
            return all.contains(q.toLowerCase(Locale.ROOT));
        }
    }

    private final List<Tool> tools = Arrays.asList(
        new Tool("QEMU", "Cross-platform execution", "Windows • macOS • Linux • supported Android hosts",
            "Open-source machine emulator and virtualizer; guest OS and hardware support depend on host capabilities.", "https://www.qemu.org/download/"),
        new Tool("Wine", "Cross-platform execution", "Linux • macOS",
            "Compatibility layer for some Windows applications; not every app or driver is supported.", "https://www.winehq.org/"),
        new Tool("Docker Desktop", "Cross-platform execution", "Windows • macOS • Linux",
            "Run supported containerized software in isolated environments; containers are not full hardware emulation.", "https://www.docker.com/products/docker-desktop/"),
        new Tool("Podman", "Cross-platform execution", "Linux • Windows • macOS",
            "Open container engine for compatible command-line workloads.", "https://podman.io/"),
        new Tool("Termux", "Cross-platform execution", "Android",
            "Linux terminal and package environment for Android; packages must match Android and CPU architecture.", "https://f-droid.org/packages/com.termux/"),
        new Tool("Nmap", "Security testing", "Windows • macOS • Linux • Android (Termux)",
            "Network discovery and security auditing on systems you own or are authorized to test.", "https://nmap.org/download.html"),
        new Tool("Wireshark", "Security testing", "Windows • macOS • Linux",
            "Packet capture and protocol analysis for authorized networks.", "https://www.wireshark.org/download.html"),
        new Tool("OWASP ZAP", "Security testing", "Windows • macOS • Linux",
            "Web application security testing for your own apps and permitted test targets.", "https://www.zaproxy.org/download/"),
        new Tool("Metasploit Framework", "Security testing", "Windows • macOS • Linux",
            "Penetration-testing framework for controlled labs and authorized assessments.", "https://docs.metasploit.com/"),
        new Tool("Kali Linux", "Security testing", "PC • Virtual machine • ARM devices",
            "Security-testing distribution; use its tools only in authorized labs.", "https://www.kali.org/get-kali/"),
        new Tool("Android SDK Platform Tools", "Android repair & diagnostics", "Windows • macOS • Linux",
            "Official ADB and Fastboot tools for debugging and owner-authorized device maintenance.", "https://developer.android.com/tools/releases/platform-tools"),
        new Tool("Android Flash Tool", "Android repair & diagnostics", "Supported Android devices • Chrome",
            "Google's official firmware flashing workflow for supported devices; flashing can erase data.", "https://flash.android.com/"),
        new Tool("Google Account Recovery", "Android account recovery", "Android • Windows • macOS • Linux",
            "Recover your own Google account; use the account previously synced to the device for supported recovery.", "https://accounts.google.com/signin/recovery"),
        new Tool("Google device protection help", "Android account recovery", "Android",
            "Official help for factory-reset protection and account verification. No FRP bypass.", "https://support.google.com/android/answer/9459346"),
        new Tool("Android screen-lock recovery", "Android account recovery", "Android",
            "Official owner recovery guidance. A factory reset may erase local data and may still require the previously synced Google Account.", "https://support.google.com/android/answer/7663172"),
        new Tool("iPhone passcode reset", "Apple recovery", "iPhone • iPad",
            "Apple's official passcode-reset and restore process for your own device; erasing may be required.", "https://support.apple.com/en-us/118430"),
        new Tool("Windows PIN reset", "Windows account recovery", "Windows",
            "Reset your own Windows sign-in PIN using Microsoft's supported recovery flow.", "https://support.microsoft.com/windows"),
        new Tool("Apple / iCloud Account Recovery", "Apple recovery", "iPhone • iPad • Mac • Windows",
            "Recover access to your own Apple Account through Apple's official process.", "https://iforgot.apple.com/"),
        new Tool("Activation Lock support", "Apple recovery", "iPhone • iPad • Mac",
            "Apple's owner-support route for Activation Lock, including proof-of-purchase guidance.", "https://support.apple.com/108934"),
        new Tool("Apple Configurator", "Apple repair & diagnostics", "macOS",
            "Apple's official device configuration and restore utility for supported Apple devices.", "https://support.apple.com/apple-configurator"),
        new Tool("Apple Devices for Windows", "Apple repair & diagnostics", "Windows",
            "Apple's official Windows app for managing, backing up, updating and restoring supported devices.", "https://apps.microsoft.com/detail/9np83lwlpz9k"),
        new Tool("Microsoft Account Recovery", "Windows account recovery", "Windows • macOS • Linux • mobile",
            "Recover your own Microsoft account and reset its password.", "https://account.live.com/password/reset"),
        new Tool("Windows sign-in recovery", "Windows account recovery", "Windows",
            "Official options for forgotten Windows sign-in PINs and passwords.", "https://support.microsoft.com/windows"),
        new Tool("Windows installation media", "Windows repair", "Windows • macOS • Linux",
            "Official Windows installation and recovery media for reinstalling your own PC.", "https://www.microsoft.com/software-download/windows11"),
        new Tool("Ubuntu", "Linux tools", "PC • server • virtual machine",
            "Official Ubuntu downloads and installation documentation.", "https://ubuntu.com/download"),
        new Tool("Fedora", "Linux tools", "PC • server • virtual machine",
            "Official Fedora Workstation and Server downloads.", "https://fedoraproject.org/workstation/download"),
        new Tool("GParted", "Linux tools", "Linux • bootable media",
            "Partition editor for disks you own; verify backups before modifying partitions.", "https://gparted.org/download.php"),
        new Tool("fwupd / LVFS", "Firmware & hardware", "Linux",
            "Open firmware-update service for supported hardware and vendor-signed updates.", "https://fwupd.org/"),
        new Tool("Carrier device unlock support", "GSM & carrier support", "iOS • Android • other phones",
            "Request a legitimate SIM/network unlock from the carrier that locked your own device.", "https://www.fcc.gov/general/cell-phone-unlocking"),
        new Tool("T-Mobile device unlock", "GSM & carrier support", "iOS • Android",
            "T-Mobile's eligibility and official device-unlock support.", "https://www.t-mobile.com/responsibility/consumer-info/policies/sim-unlock-policy"),
        new Tool("AT&T device unlock", "GSM & carrier support", "iOS • Android",
            "AT&T's official device-unlock request and eligibility check.", "https://www.att.com/deviceunlock/"),
        new Tool("Verizon device unlock policy", "GSM & carrier support", "iOS • Android",
            "Verizon's official device-unlock policy and support.", "https://www.verizon.com/support/device-unlocking-policy/"),
        new Tool("Google Account deletion", "Account management", "Web • Android • PC",
            "Delete your own Google Account or selected Google services after reviewing data export.", "https://myaccount.google.com/delete-services-or-account"),
        new Tool("Apple / iCloud data & privacy", "Account management", "iOS • macOS • Windows • web",
            "Request a copy of your data or delete your own Apple Account.", "https://privacy.apple.com/"),
        new Tool("Windows local account management", "Windows account recovery", "Windows",
            "Official instructions to add, change or remove a local account on a PC you administer.", "https://support.microsoft.com/windows"),
        new Tool("Linux local account management", "Linux tools", "Linux",
            "Reference for managing local users on systems you administer; use normal administrator authentication.", "https://man7.org/linux/man-pages/man8/userdel.8.html"),
        new Tool("Microsoft account closure", "Account management", "Windows • web",
            "Close your own Microsoft account after reviewing subscriptions, balances and recovery options.", "https://account.live.com/closeaccount.aspx"),
        new Tool("Git", "Developer tools", "Windows • macOS • Linux • Android (Termux)",
            "Distributed version control for source code and project history.", "https://git-scm.com/downloads"),
        new Tool("GitHub CLI", "Developer tools", "Windows • macOS • Linux",
            "Manage repositories, issues, pull requests and releases from the command line.", "https://cli.github.com/"),
        new Tool("Android Studio", "Developer tools", "Windows • macOS • Linux",
            "Official Android IDE with SDK Manager, emulator and build tools.", "https://developer.android.com/studio"),
        new Tool("Visual Studio Code", "Developer tools", "Windows • macOS • Linux",
            "Extensible code editor with debugging and source-control integrations.", "https://code.visualstudio.com/"),
        new Tool("Python", "Developer tools", "Windows • macOS • Linux • Android (Termux)",
            "Python runtime and official documentation for automation and application development.", "https://www.python.org/downloads/"),
        new Tool("Node.js", "Developer tools", "Windows • macOS • Linux",
            "JavaScript runtime and package ecosystem for local development.", "https://nodejs.org/en/download"),
        new Tool("Go", "Developer tools", "Windows • macOS • Linux",
            "Official Go compiler, standard library and tooling.", "https://go.dev/dl/"),
        new Tool("Rust", "Developer tools", "Windows • macOS • Linux",
            "Rust compiler and Cargo toolchain from the official project.", "https://www.rust-lang.org/tools/install"),
        new Tool("curl", "Network diagnostics", "Windows • macOS • Linux • Android (Termux)",
            "Transfer data and inspect HTTP/API behavior against systems you are permitted to access.", "https://curl.se/download.html"),
        new Tool("OpenSSL", "Network diagnostics", "Windows • macOS • Linux • Android (Termux)",
            "TLS, certificate and cryptographic diagnostics for authorized administration.", "https://www.openssl.org/source/"),
        new Tool("DNS utilities (BIND)", "Network diagnostics", "Windows • macOS • Linux",
            "Includes dig and related tools for DNS troubleshooting.", "https://www.isc.org/bind/"),
        new Tool("MTR", "Network diagnostics", "Linux • macOS",
            "Combine route tracing and latency measurements on networks you administer.", "https://www.bitwizard.nl/mtr/"),
        new Tool("iperf3", "Network diagnostics", "Windows • macOS • Linux",
            "Measure throughput between endpoints you control.", "https://iperf.fr/iperf-download.php"),
        new Tool("Trivy", "Security testing", "Windows • macOS • Linux",
            "Scan your own source, container images and dependencies for known vulnerabilities and misconfigurations.", "https://trivy.dev/"),
        new Tool("OSV-Scanner", "Security testing", "Windows • macOS • Linux",
            "Check project dependencies against the Open Source Vulnerabilities database.", "https://google.github.io/osv-scanner/"),
        new Tool("Syft", "Security testing", "Windows • macOS • Linux",
            "Generate software bills of materials for container images and filesystems you own.", "https://github.com/anchore/syft"),
        new Tool("Grype", "Security testing", "Windows • macOS • Linux",
            "Find known vulnerabilities in software packages and SBOMs.", "https://github.com/anchore/grype"),
        new Tool("Semgrep", "Security testing", "Windows • macOS • Linux",
            "Static analysis for source code in repositories you own or are authorized to review.", "https://semgrep.dev/docs/"),
        new Tool("Lynis", "Security testing", "Linux • macOS",
            "Audit system configuration and security posture on systems you administer.", "https://cisofy.com/lynis/"),
        new Tool("tcpdump", "Network diagnostics", "Linux • macOS • Android (root/compatible host)",
            "Command-line packet capture for networks where you have monitoring permission.", "https://www.tcpdump.org/"),
        new Tool("KeePassXC", "Privacy & credentials", "Windows • macOS • Linux",
            "Offline password manager; protect the database with a strong master password and backups.", "https://keepassxc.org/download/"),
        new Tool("VeraCrypt", "Privacy & credentials", "Windows • macOS • Linux",
            "Encrypt local files, volumes and removable drives you own.", "https://www.veracrypt.fr/en/Downloads.html"),
        new Tool("Bitwarden", "Privacy & credentials", "Windows • macOS • Linux • Android • iOS • web",
            "Password manager with official clients and account recovery guidance.", "https://bitwarden.com/download/"),
        new Tool("ExifTool", "Privacy & forensics", "Windows • macOS • Linux",
            "Inspect and manage metadata in files you own or are authorized to examine.", "https://exiftool.org/"),
        new Tool("Autopsy", "Privacy & forensics", "Windows • Linux",
            "Digital forensics platform for analyzing disk images and evidence with proper authorization.", "https://www.autopsy.com/download/"),
        new Tool("DB Browser for SQLite", "Developer tools", "Windows • macOS • Linux",
            "Inspect and edit SQLite databases with a desktop interface.", "https://sqlitebrowser.org/dl/"),
        new Tool("Postman", "Developer tools", "Windows • macOS • Linux • web",
            "Design and test APIs using endpoints and credentials you are authorized to use.", "https://www.postman.com/downloads/")
    );

    private LinearLayout list;
    private EditText search;
    private String category = "All categories";
    private final Set<Tool> selected = new HashSet<>();
    private Button selectedButton;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        setTitle("PHANTOM TOOL CATALOG");
        LinearLayout root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14),dp(14),dp(14),dp(14));
        root.setBackgroundColor(0xFF10131B);

        TextView heading=new TextView(this);
        heading.setText("PHANTOM TOOL CATALOG  •  v0.5");
        heading.setTextColor(0xFFE7ECF5);
        heading.setTextSize(21);
        heading.setTypeface(null,1);
        root.addView(heading);

        TextView notice=new TextView(this);
        notice.setText("Official publisher and carrier links only. Recovery actions are for accounts and devices you own or are authorized to manage. No Activation Lock, FRP, screen-lock, password, or carrier-security bypasses are included. Confirm compatibility and checksums on the publisher's site before installing.");
        notice.setTextColor(0xFFFFCC80);
        notice.setTextSize(12);
        notice.setPadding(0,dp(8),0,dp(10));
        root.addView(notice);

        search=new EditText(this);
        search.setSingleLine(true);
        search.setHint("Search tools, devices, platforms or recovery");
        search.setTextColor(0xFFFFFFFF);
        search.setHintTextColor(0xFF8793A4);
        root.addView(search,new LinearLayout.LayoutParams(-1,-2));

        selectedButton=new Button(this);
        selectedButton.setAllCaps(false);
        selectedButton.setText("Open selected official pages (0)");
        selectedButton.setOnClickListener(v->openSelected());
        root.addView(selectedButton,new LinearLayout.LayoutParams(-1,-2));

        LinearLayout categories=new LinearLayout(this);
        categories.setOrientation(LinearLayout.HORIZONTAL);
        String[] cats={"All categories","Security testing","Cross-platform","Developer tools","Network diagnostics","Privacy","Android","Apple","Windows","Linux","GSM","Account"};
        for(String c:cats) {
            Button b=new Button(this);
            b.setText(c);
            b.setAllCaps(false);
            b.setTextSize(11);
            b.setOnClickListener(v->{ category=c; render(); });
            categories.addView(b,new LinearLayout.LayoutParams(-2,-2));
        }
        HorizontalScrollView categoryScroll=new HorizontalScrollView(this);
        categoryScroll.setHorizontalScrollBarEnabled(true);
        categoryScroll.addView(categories);
        root.addView(categoryScroll);

        ScrollView scroll=new ScrollView(this);
        list=new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s,int st,int count,int after) {}
            @Override public void onTextChanged(CharSequence s,int st,int before,int count) { render(); }
            @Override public void afterTextChanged(Editable e) {}
        });
        setContentView(root);
        render();
    }

    private void render() {
        if(list==null) return;
        list.removeAllViews();
        String q=search==null?"":search.getText().toString().trim();
        int count=0;
        for(Tool t:tools) {
            if(!"All categories".equals(category) && !t.category.toLowerCase(Locale.ROOT).contains(category.toLowerCase(Locale.ROOT))) {
                if(!("Android".equals(category) && t.platforms.contains("Android"))
                    && !("Apple".equals(category) && (t.platforms.contains("Apple") || t.platforms.contains("iPhone") || t.platforms.contains("iPad") || t.platforms.contains("iOS") || t.platforms.contains("Mac")))
                    && !("Windows".equals(category) && t.platforms.contains("Windows"))
                    && !("Linux".equals(category) && t.platforms.contains("Linux"))
                    && !("GSM".equals(category) && t.category.contains("GSM"))
                    && !("Account".equals(category) && t.category.contains("account"))
                    && !("Cross-platform".equals(category) && t.category.contains("Cross-platform"))) continue;
            }
            if(!t.matches(q)) continue;
            count++;
            LinearLayout card=new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(12),dp(10),dp(12),dp(10));
            card.setBackgroundColor(0xFF202735);
            LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);
            cp.topMargin=dp(8);
            TextView title=new TextView(this);
            title.setText(t.name);
            title.setTextColor(0xFF8DC8FF);
            title.setTextSize(16);
            title.setTypeface(null,1);
            card.addView(title);
            CheckBox pick=new CheckBox(this);
            pick.setText("Add to selected downloads");
            pick.setTextColor(0xFFBAC4D3);
            pick.setChecked(selected.contains(t));
            pick.setOnCheckedChangeListener((button,checked)->{
                if(checked) selected.add(t); else selected.remove(t);
                updateSelectedLabel();
            });
            card.addView(pick);
            TextView detail=new TextView(this);
            detail.setText(t.category+"  •  "+t.platforms+"\n"+t.summary);
            detail.setTextColor(0xFFBAC4D3);
            detail.setTextSize(12);
            detail.setPadding(0,dp(5),0,dp(8));
            card.addView(detail);
            Button open=new Button(this);
            open.setText("Open official download / support page");
            open.setAllCaps(false);
            open.setOnClickListener(v->openOfficial(t.url));
            card.addView(open);
            list.addView(card,cp);
        }
        updateSelectedLabel();
        if(count==0) {
            TextView empty=new TextView(this);
            empty.setText("No catalog entries match this filter.");
            empty.setTextColor(0xFFBAC4D3);
            list.addView(empty);
        }
    }

    private void updateSelectedLabel() {
        if(selectedButton!=null) selectedButton.setText("Open selected official pages ("+selected.size()+")");
    }
    private void openSelected() {
        if(selected.isEmpty()) {
            Toast.makeText(this,"Select at least one tool first.",Toast.LENGTH_LONG).show();
            return;
        }
        List<Tool> copy=new ArrayList<>(selected);
        selected.clear();
        updateSelectedLabel();
        for(Tool tool:copy) openOfficial(tool.url);
        Toast.makeText(this,"Opened official pages for "+copy.size()+" selected tools. Complete downloads on each publisher site.",Toast.LENGTH_LONG).show();
        render();
    }
    private void openOfficial(String address) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(address))); }
        catch(Exception e) { Toast.makeText(this,"No browser is available.",Toast.LENGTH_LONG).show(); }
    }
    private int dp(int value) { return (int)(value*getResources().getDisplayMetrics().density+0.5f); }
}
