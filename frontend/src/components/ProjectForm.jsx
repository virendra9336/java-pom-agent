import React, { useState, useEffect } from 'react';
import axios from 'axios';
import { Container, Card, Form, Button, ProgressBar, Alert, Badge } from 'react-bootstrap';
import { GitBranch, Play, CheckCircle, AlertCircle, Loader2, ArrowRight } from 'lucide-react';

const ProjectForm = () => {
    const [repoUrl, setRepoUrl] = useState('');
    const [targetVersion, setTargetVersion] = useState('3.2.5');

    // Status: idle, analyzing, ready_for_pr, creating_pr, completed, error
    const [status, setStatus] = useState('idle');
    const [projectId, setProjectId] = useState(null);
    const [logs, setLogs] = useState([]);
    const [prLink, setPrLink] = useState('');
    const [githubToken, setGithubToken] = useState('');

    // Poll for status updates (mock implementation for now until backend supports it)
    useEffect(() => {
        let interval;
        if (status === 'analyzing' && projectId) {
            interval = setInterval(async () => {
                try {
                    const res = await axios.get(`/api/project/${projectId}`);

                    // Always update logs from backend
                    if (res.data.logs) {
                        // Backend sends one big string, split it for display
                        setLogs(res.data.logs.split('\n'));
                    }

                    if (res.data.status === 'READY_FOR_PR') {
                        setStatus('ready_for_pr');
                    } else if (res.data.status === 'FAILED') {
                        setStatus('error');
                    }
                } catch (e) {
                    console.error("Polling error", e);
                }
            }, 2000);
        }
        return () => clearInterval(interval);
    }, [status, projectId]);

    const handleAnalyze = async (e) => {
        e.preventDefault();
        setStatus('analyzing');
        setLogs(prev => [...prev, `Starting analysis for ${repoUrl}...`]);
        // Do NOT reset token here, as we just typed it in

        try {
            // Updated endpoint to split workflow
            const response = await axios.post('/api/project/analyze', {
                repoUrl,
                targetSpringBootVersion: targetVersion,
                githubToken: githubToken
            });
            setProjectId(response.data.id);
            setLogs(prev => [...prev, "Job started. ID: " + response.data.id]);
        } catch (error) {
            console.error(error);
            setLogs(prev => [...prev, `Error: ${error.message}`]);
            setStatus('error');
        }
    };

    const handleCreatePr = async () => {
        if (!githubToken) {
            alert("No GitHub Token found. Please restart and provide it at the beginning.");
            return;
        }
        setStatus('creating_pr');
        setLogs(prev => [...prev, "Creating Pull Request..."]);
        try {
            const response = await axios.post(`/api/project/${projectId}/pr`, {
                githubToken: githubToken
            });
            setPrLink(response.data.prUrl);
            setStatus('completed');
            setLogs(prev => [...prev, `Success! PR Created: ${response.data.prUrl}`]);
        } catch (error) {
            console.error(error);
            setLogs(prev => [...prev, `Error creating PR: ${error.message}`]);
            setStatus('error');
        }
    };


    return (
        <Container className="mt-5">
            <Card className="shadow-lg">
                <Card.Header className="bg-primary text-white d-flex align-items-center gap-2">
                    <GitBranch />
                    <h4 className="mb-0">Java POM Agent</h4>
                </Card.Header>
                <Card.Body>
                    <Form onSubmit={handleAnalyze}>
                        <Form.Group className="mb-3">
                            <Form.Label>Git Repository URL</Form.Label>
                            <Form.Control
                                type="text"
                                placeholder="https://github.com/username/repo.git"
                                value={repoUrl}
                                onChange={(e) => setRepoUrl(e.target.value)}
                                disabled={status !== 'idle'}
                                required
                            />
                        </Form.Group>

                        <Form.Group className="mb-3">
                            <Form.Label>GitHub Personal Access Token (repo scope)</Form.Label>
                            <Form.Control
                                type="password"
                                placeholder="ghp_..."
                                value={githubToken}
                                onChange={(e) => setGithubToken(e.target.value)}
                                disabled={status !== 'idle'}
                            />
                            <Form.Text className="text-muted">
                                Required for cloning private repos and creating PRs.
                            </Form.Text>
                        </Form.Group>

                        <Form.Group className="mb-3">
                            <Form.Label>Target Spring Boot Version</Form.Label>
                            <Form.Control
                                type="text"
                                placeholder="3.2.5"
                                value={targetVersion}
                                onChange={(e) => setTargetVersion(e.target.value)}
                                disabled={status !== 'idle'}
                            />
                        </Form.Group>

                        {status === 'idle' && (
                            <Button variant="primary" type="submit" className="w-100 d-flex justify-content-center align-items-center gap-2">
                                <Play size={18} /> Start Upgrade
                            </Button>
                        )}
                    </Form>

                    {/* Progress Section */}
                    {status === 'analyzing' && (
                        <div className="mt-4 text-center">
                            <Alert variant="info">
                                <Loader2 className="animate-spin me-2" />
                                Analyzing project, cloning, updating dependencies, and building...
                            </Alert>
                            <ProgressBar animated now={60} label="Processing..." />
                        </div>
                    )}

                    {/* Approval Section */}
                    {status === 'ready_for_pr' && (
                        <div className="mt-4">
                            <Alert variant="success">
                                <CheckCircle className="me-2" />
                                Project updated and verified! Ready to create Pull Request.
                            </Alert>
                            <Form.Group className="mb-3">
                                <Form.Label>GitHub Personal Access Token (repo scope)</Form.Label>
                                <Form.Control
                                    type="password"
                                    placeholder="ghp_..."
                                    value={githubToken}
                                    onChange={(e) => setGithubToken(e.target.value)}
                                />
                                <Form.Text className="text-muted">
                                    Required to push changes and create PR. Not stored permanently.
                                </Form.Text>
                            </Form.Group>
                            <Button variant="success" onClick={handleCreatePr} className="w-100 d-flex justify-content-center align-items-center gap-2">
                                Accept & Create PR <ArrowRight size={18} />
                            </Button>
                        </div>
                    )}

                    {/* Completion Section */}
                    {status === 'completed' && (
                        <div className="mt-4">
                            <Alert variant="success">
                                <h5>Success!</h5>
                                <p>Pull Request created successfully.</p>
                                <a href={prLink} target="_blank" rel="noopener noreferrer" className="btn btn-outline-success">
                                    View Pull Request
                                </a>
                            </Alert>
                        </div>
                    )}

                    {/* Error Section */}
                    {status === 'error' && (
                        <div className="mt-4">
                            <Alert variant="danger">
                                <AlertCircle className="me-2" />
                                An error occurred. Please check the logs below.
                            </Alert>
                            <Button variant="outline-secondary" onClick={() => setStatus('idle')}>Try Again</Button>
                        </div>
                    )}

                    {/* Logs Panel */}
                    {(logs.length > 0) && (
                        <div className="mt-4 p-3 bg-dark text-light rounded font-monospace" style={{ maxHeight: '200px', overflowY: 'auto' }}>
                            <small className="text-secondary">Logs:</small>
                            {logs.map((log, i) => (
                                <div key={i}>{log}</div>
                            ))}
                        </div>
                    )}
                </Card.Body>
            </Card>
        </Container>
    );
};

export default ProjectForm;
