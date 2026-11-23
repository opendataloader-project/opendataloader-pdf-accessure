# Contributing to This Project

Thank you for your interest in contributing!
We welcome contributions from everyone. This document outlines the guidelines for how to contribute effectively and
respectfully.

This library adds tagged PDF and formatted HTML output to
[opendataloader-pdf](https://github.com/opendataloader-project/opendataloader-pdf) (core). A change of the extraction
itself (the layout, the reading order, the tables) belongs in core. A change of the tagging engine, the tagged PDF, or
the formatted HTML belongs here.

---

## 📌 Types of Contributions We Welcome

- 🛠️ **Code contributions** (bug fixes, performance improvements, new features)
- 🐞 **Bug reports**
- 💡 **Feature suggestions**
- 📚 **Improving documentation**

---

## ❓ How to Ask Questions

1. Check the [README](./README.md) and the existing
   [issues](https://github.com/opendataloader-project/opendataloader-pdf-accessure/issues) first.
2. Ask about this library in a new issue. Ask about the core CLI and its options in the
   [Discussions Q&A](https://github.com/opendataloader-project/opendataloader-pdf/discussions/categories/q-a) of
   opendataloader-pdf.

---

## 🐛 How to Report Bugs

Use the **Bug report** issue form. We reproduce each bug before we fix it, so the form asks for:

- What happened, and what you expected
- How you run it (the CLI or the Java library), and the version
- The output (tagged PDF, formatted HTML, or another format), and the exact command or code
- The document, or a description of it if you cannot share it
- Your environment (OS, `java -version`)

Do not attach a document that contains private or confidential data.

To report a security issue, see [SECURITY.md](.github/SECURITY.md). Do not open a public issue for it.

---

## 💡 How to Suggest a Feature

1. Search the existing issues to avoid duplicates.
2. Use the **Feature request** issue form. Describe the problem first, then your idea and the alternatives.
3. A new option, a new default, a new output, or a new dependency needs a decision by the maintainers. Wait for that
   decision before you send a pull request.

---

## 🔧 How to Contribute Code

### Step-by-Step Process

1. **Fork** the repository.
2. **Clone** your fork:

   ```bash
   git clone https://github.com/your-username/opendataloader-pdf-accessure.git
   cd opendataloader-pdf-accessure
   ```

3. **Create a feature branch:**

   ```bash
   git checkout -b my-feature
   ```

4. **Build and test**, as CI does:

   **Prerequisites:** Java 17+ (the code targets Java 11, the tests need Java 17, and CI uses Java 17), Maven.

   ```bash
   mvn -B clean verify
   ```

   `target/` then has the thin jar (the library) and the shaded jar (the CLI).

5. Make your changes, **test** them, and commit them with a sign-off (`git commit -s`, see
   [CLA and DCO Requirements](#-cla-and-dco-requirements)). To check a change of the tagging engine against core, see
   "Verify a change" in the [README](./README.md).
6. **Push** your branch:

   ```bash
   git push origin my-feature
   ```

7. **Open a Pull Request** (PR) against the `main` branch, and fill in the pull request template.
8. **Sign the CLA** if CLA assistant asks you to. It comments on your first pull request with a link to sign.
9. Respond to review comments and update your PR as needed.

### After You Open a Pull Request

- CLA assistant checks that you have signed the CLA. A pull request cannot be merged until you sign it.
- If the pull request changes `src/`, `pom.xml`, or `.github/workflows/`, CI builds the jars and runs the tests
  (`mvn -B clean verify`). A change outside these paths, for example only the documentation, does not start it.
- A maintainer reviews the pull request.

---

## 🧹 Coding Style & Guidelines

- Follow existing code conventions. Each new Java file starts with the Apache License 2.0 header that the other files
  of `src/` have.
- Write unit tests for any new or changed logic.
- Keep your changes minimal and focused.
- If you add, remove, or change a runtime dependency, update `THIRD_PARTY/` (the license and the notice of each
  component). The jars include it as `META-INF/THIRD_PARTY/`.

## 🔁 Compatibility of Released Options

Users run the CLI from scripts and call the library from their code. A removed option, option value, or public API
breaks them on update.

- Do not remove an option, an option value, or a public API that a release has shipped.
- To replace one, keep the old one working, leave it out of the help and the docs, and print a deprecation warning that
  names the replacement.

## ✅ Commit Message Guidelines

Use [Conventional Commits](https://www.conventionalcommits.org/en/v1.0.0/#summary):

```
<type>(<scope>): <short summary>
```

For example: `fix(tagging): give each of two annotations in one place its element`.

- Common types: `feat`, `fix`, `perf`, `refactor`, `test`, `docs`, `build`, `chore`, `ci`.
- Use the same format for the pull request title.

---

## 📝 CLA and DCO Requirements

### Contributor License Agreement (CLA)

Before we can merge your first pull request, you need to sign the OpenDataLoader Contributor License Agreement (CLA).
You sign it once with your GitHub account, and it covers your later contributions.

1. Open your pull request.
2. CLA assistant comments on it with a link to the CLA.
3. Read the CLA and sign it with your GitHub account.
4. The CLA check on your pull request turns green.

If you contribute on behalf of your employer, make sure your employer has authorized you to do so, as the CLA requires.
For questions about the CLA, contact [open.dataloader@hancom.com](mailto:open.dataloader@hancom.com).

### Developer Certificate of Origin (DCO)

To sign the DCO (Developer Certificate of Origin), add `Signed-off-by` to your commit message:

```
git commit -s -m "your message"
```

Make sure your Git config contains your real name and email.

Thank you again for helping us improve this project! 🙌
