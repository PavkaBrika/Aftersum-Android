"""List issues fixed by merged development PRs in the current release."""
import json
import os
import subprocess

REPO = os.environ["GITHUB_REPOSITORY"]
START = "<!-- aftersum-release-issues:start -->"
END = "<!-- aftersum-release-issues:end -->"


def gh(*args, payload=None):
    return subprocess.check_output(
        ["gh", *args], text=True,
        input=json.dumps(payload) if payload is not None else None,
    )


def collect(base, head):
    commits = set(gh(
        "api", "--paginate", f"repos/{REPO}/compare/{base}...{head}?per_page=100",
        "--jq", ".commits[].sha",
    ).splitlines())
    owner, name = REPO.split("/")
    query = """
    query($owner:String!, $name:String!, $endCursor:String) {
      repository(owner:$owner, name:$name) {
        pullRequests(baseRefName:"develop_main", states:MERGED,
                     first:100, after:$endCursor) {
          pageInfo { hasNextPage endCursor }
          nodes { number mergeCommit { oid } }
        }
      }
    }
    """
    rows = gh("api", "graphql", "--paginate", "-f", f"query={query}",
              "-f", f"owner={owner}", "-f", f"name={name}", "--jq",
              '.data.repository.pullRequests.nodes[] | [.number, .mergeCommit.oid] | @tsv')
    issues = set()
    for row in rows.splitlines():
        number, sha = row.split("\t")
        if sha in commits:
            refs = json.loads(gh("pr", "view", number, "-R", REPO,
                                 "--json", "closingIssuesReferences"))
            for issue in refs["closingIssuesReferences"]:
                repo = issue["repository"]
                if f'{repo["owner"]["login"]}/{repo["name"]}'.lower() == REPO.lower():
                    issues.add(issue["number"])
    return sorted(issues)


def release_body(body, issues):
    lines = [f"Closes #{number}" for number in issues]
    block = "\n".join([START, "### Исправленные задачи", "", *lines, END]) if lines else ""
    if START not in body and END not in body:
        return body + ("\n\n" if body else "") + block if block else body
    if body.count(START) != 1 or body.count(END) != 1 or body.index(END) < body.index(START):
        raise ValueError("Check release issue markers in the PR description")
    before, rest = body.split(START)
    return before + block + rest.split(END)[1]


def main():
    prs = json.loads(gh("pr", "list", "-R", REPO, "--base", "master", "--head",
                        "develop_main", "--json", "number,isCrossRepository"))
    prs = [pr for pr in prs if not pr["isCrossRepository"]]
    if not prs:
        print("No open release PR. Preview:", collect("master", "develop_main"))
        return
    for pr in prs:
        api = f'repos/{REPO}/pulls/{pr["number"]}'
        release = json.loads(gh("api", api))
        issues = collect(release["base"]["sha"], release["head"]["sha"])
        latest = json.loads(gh("api", api))
        if (latest["state"] != "open" or latest["base"]["ref"] != "master"
                or latest["head"]["sha"] != release["head"]["sha"]):
            continue
        body = latest["body"] or ""
        updated = release_body(body, issues)
        if updated != body:
            gh("api", "--method", "PATCH", api, "--input", "-", "--silent",
               payload={"body": updated})
        print(f'Release #{pr["number"]} issues: {issues}')


if __name__ == "__main__":
    main()
