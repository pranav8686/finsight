"""Topic discussions and a common desk for traders."""
from contextlib import closing
from flask import Blueprint, abort, redirect, render_template, request, session, url_for
from portfolio import portfolio_db, token, verify
import sip_demo

bp = Blueprint("community", __name__)
ROOMS = {"traders":"Traders’ Corner","sip":"SIP investors","equity":"Long-term equity",
         "ipo":"IPO discussions","beginners":"New investors"}


def database():
    db = portfolio_db()
    db.executescript("""
      CREATE TABLE IF NOT EXISTS forum_posts (
        id INTEGER PRIMARY KEY, room TEXT NOT NULL, author TEXT NOT NULL, title TEXT NOT NULL,
        body TEXT NOT NULL, created TEXT DEFAULT CURRENT_TIMESTAMP NOT NULL
      );
      CREATE TABLE IF NOT EXISTS forum_replies (
        id INTEGER PRIMARY KEY, post INTEGER NOT NULL, author TEXT NOT NULL, body TEXT NOT NULL,
        created TEXT DEFAULT CURRENT_TIMESTAMP NOT NULL
      );
      CREATE TABLE IF NOT EXISTS forum_votes (post INTEGER, author TEXT, PRIMARY KEY(post, author));
      CREATE INDEX IF NOT EXISTS forum_room ON forum_posts(room,id);
      CREATE INDEX IF NOT EXISTS forum_thread ON forum_replies(post,id);
    """)
    return db


@bp.route("/community/<room>", methods=["GET","POST"])
def room_view(room):
    if room not in ROOMS:
        abort(404)
    author=session.get("member")
    if author==sip_demo.OWNER:
        author=session.get("studio_id")
    error=None
    active=request.args.get("thread",type=int)
    sort=request.args.get("sort","new")
    order="votes DESC, p.id DESC" if sort=="top" else "p.id DESC"
    with closing(database()) as db, db:
        if request.method=="POST":
            if not author:
                return redirect(url_for("portfolio.account",mode="signin"))
            verify()
            action=request.form.get("action")
            body=request.form.get("body","").strip()
            if action=="post":
                title=request.form.get("title","").strip()
                if not 1<=len(title)<=120 or not 1<=len(body)<=3000:
                    error="Enter a title and a discussion of up to 3,000 characters."
                else:
                    active=db.execute("INSERT INTO forum_posts(room,author,title,body) VALUES(?,?,?,?)",
                                      (room,author,title,body)).lastrowid
            else:
                active=request.form.get("thread",type=int)
                if not db.execute("SELECT 1 FROM forum_posts WHERE id=? AND room=?",(active,room)).fetchone():
                    abort(404)
                if action=="reply" and 1<=len(body)<=3000:
                    db.execute("INSERT INTO forum_replies(post,author,body) VALUES(?,?,?)",(active,author,body))
                elif action=="vote":
                    db.execute("INSERT OR IGNORE INTO forum_votes VALUES(?,?)",(active,author))
                elif action=="unvote":
                    db.execute("DELETE FROM forum_votes WHERE post=? AND author=?",(active,author))
                else:
                    error="Enter a reply of up to 3,000 characters."
            if not error:
                return redirect(url_for("community.room_view",room=room,thread=active,sort=sort),303)
        query="""SELECT p.*, (SELECT COUNT(*) FROM forum_votes WHERE post=p.id) votes,
                 EXISTS(SELECT 1 FROM forum_votes WHERE post=p.id AND author=?) voted,
                 (SELECT COUNT(*) FROM forum_replies WHERE post=p.id) replies
                 FROM forum_posts p WHERE p.room=?"""
        posts=db.execute(query+" ORDER BY "+order+" LIMIT 100",(author,room)).fetchall()
        thread=db.execute(query+" AND p.id=?",(author,room,active)).fetchone() if active else None
        replies=db.execute("SELECT * FROM forum_replies WHERE post=? ORDER BY id",(active,)).fetchall() if thread else []
    return render_template("_discussion.html" if request.args.get("fragment")=="1" else "community.html",
                           rooms=ROOMS,room=room,posts=posts,thread=thread,replies=replies,
                           csrf=token(),error=error,sort=sort)
